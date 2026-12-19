package com.x1m.wxantirecall;

import android.app.Application;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * X1m's minimal WeChat anti-recall module for the domestic WeChat 8.0.80 build (versionCode 3220).
 *
 * Ported from the MIT-licensed yylsping/wechat-anti-recall 1.5.0 architecture, reduced to the
 * verified CN 3220 revoke path:
 *   - revoke handler: w41.u#c(String,long,com.tencent.mm.modelbase.p0,String,String,String)
 *   - message store:   com.tencent.mm.storage.g9 (U3 find, Zb insert)
 *   - message row:     com.tencent.mm.storage.f9 / superclass lm.d8
 *
 * Incoming recalls are recognised from the untouched original row (isSend == 0) and the revoke
 * handler's local rewrite is skipped. A plain type=10000 system notice is inserted after 800 ms.
 * Self recalls and already-processed recall rows are delegated to WeChat untouched.
 */
public final class X1mAntiRecall extends XposedModule {
    static final String TAG = "X1mAntiRecall";
    static final String TARGET_PACKAGE = "com.tencent.mm";
    static final String SUPPORTED_VERSION_NAME = "8.0.80";
    static final long SUPPORTED_VERSION_CODE = 3220L;
    static final int NOTICE_TYPE = 10000;
    static final long NOTICE_DELAY_MS = 800L;
    static final int CACHE_LIMIT = 512;

    // Verified CN 3220 obfuscated names.
    static final String CLS_CONSUMER = "w41.u";
    static final String M_REVOKE = "c";
    static final String CLS_ENVELOPE = "com.tencent.mm.modelbase.p0";
    static final String CLS_STORAGE = "com.tencent.mm.storage.g9";
    static final String M_FIND = "U3";
    static final String M_INSERT = "Zb";
    static final String CLS_MESSAGE = "com.tencent.mm.storage.f9";
    static final String M_IS_SEND = "A0";
    static final String M_SET_TALKER = "t1";
    static final String M_SET_CONTENT = "a1";
    static final String M_SET_CREATE_TIME = "d1";
    static final String M_SET_TYPE = "setType";
    static final String M_SET_IS_SEND = "j1";
    static final String M_SET_STATUS = "s1";
    static final String M_SET_RESERVED = "q1";
    static final String CLS_PLUGIN_FACTORY = "zp0.j1";
    static final String CLS_PLUGIN_C4 = "gp3.c4";
    static final String M_H2_GET_STORAGE = "Pj";

    private static final String[] REVOKE_PHRASES = {
            "\u64a4\u56de\u4e86\u4e00\u6761\u6d88\u606f",
            "\u64a4\u56de\u4e00\u6761\u6d88\u606f",
            "\u64a4\u56de"
    };

    private final AtomicBoolean runtimeHooksArmed = new AtomicBoolean(false);
    private boolean businessHooksInstalled;
    private final Map<String, Boolean> noticeScheduled = boundedSet();

    private volatile boolean mainProcess;
    private volatile ReflectionCache cache;
    private volatile Handler mainHandler;
    private volatile Object storage;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        mainProcess = TARGET_PACKAGE.equals(param.getProcessName());
        if (!mainProcess) return;
        info("module loaded; framework=" + getFrameworkName() + ' ' + getFrameworkVersion()
                + " api=" + getApiVersion());
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!mainProcess || !TARGET_PACKAGE.equals(param.getPackageName())
                || !param.isFirstPackage()) {
            return;
        }
        if (!runtimeHooksArmed.compareAndSet(false, true)) return;
        final ClassLoader earlyLoader = param.getClassLoader();
        info("arming runtime binding; early=" + loaderId(earlyLoader));
        try {
            Method attach = Application.class.getDeclaredMethod("attach", Context.class);
            attach.setAccessible(true);
            hook(attach)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("x1m-antirecall.application-attach")
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        Object app = chain.getThisObject();
                        if (app instanceof Context) {
                            tryBindRuntime((Context) app, earlyLoader, "after_attach", true);
                        }
                        return result;
                    });
            info("Application.attach boundary armed");
        } catch (Throwable error) {
            failure("failed to arm Application.attach", error);
        }
        try {
            // CN 3220 with Tinker hot patches: Application.getClassLoader() becomes the
            // DelegateLastClassLoader carrying tinker_classN.apk only after attach/onCreate.
            // Bind to the real host Context loader instead of the early base-APK loader.
            Method appCreate = Instrumentation.class.getDeclaredMethod(
                    "callApplicationOnCreate", Application.class);
            appCreate.setAccessible(true);
            hook(appCreate)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("x1m-antirecall.app-oncreate")
                    .intercept(chain -> {
                        Object app = chain.getArg(0);
                        if (app instanceof Context) {
                            tryBindRuntime((Context) app, earlyLoader, "before_app_onCreate", true);
                        }
                        Object result = chain.proceed();
                        if (app instanceof Context) {
                            tryBindRuntime((Context) app, earlyLoader, "after_app_onCreate", false);
                        }
                        return result;
                    });
            info("Instrumentation.callApplicationOnCreate boundary armed");
        } catch (Throwable error) {
            failure("failed to arm callApplicationOnCreate", error);
        }
        try {
            Method create = Instrumentation.class.getDeclaredMethod(
                    "callActivityOnCreate", Activity.class, Bundle.class);
            create.setAccessible(true);
            hook(create)
                    .setPriority(XposedInterface.PRIORITY_HIGHEST)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("x1m-antirecall.activity-oncreate")
                    .intercept(chain -> {
                        Object activity = chain.getArg(0);
                        if (activity instanceof Context) {
                            tryBindRuntime((Context) activity, earlyLoader, "before_activity_onCreate", false);
                        }
                        return chain.proceed();
                    });
            info("Instrumentation.callActivityOnCreate fallback armed");
        } catch (Throwable error) {
            failure("failed to arm callActivityOnCreate", error);
        }
    }

    private synchronized void tryBindRuntime(Context host, ClassLoader early, String stage,
                                             boolean waitIfEarly) {
        try {
            if (!mainProcess || businessHooksInstalled) return;
            ClassLoader runtime = host.getClassLoader();
            info("loader probe stage=" + stage + " early=" + loaderId(early)
                    + " runtime=" + loaderId(runtime));
            if (runtime == null) return;
            if (waitIfEarly && runtime == early) {
                info("binding deferred stage=" + stage + " reason=runtime loader equals early loader");
                return;
            }
            installBusinessHooks(host, early, runtime, stage);
        } catch (Throwable error) {
            failure("runtime binding error stage=" + stage, error);
        }
    }

    private void installBusinessHooks(Context host, ClassLoader early, ClassLoader loader,
                                      String stage) {
        try {
            Context appContext = host.getApplicationContext();
            PackageInfo info = appContext.getPackageManager().getPackageInfo(TARGET_PACKAGE, 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode() : info.versionCode;
            info("WeChat " + info.versionName + " (" + versionCode + ") detected");
            if (!SUPPORTED_VERSION_NAME.equals(info.versionName)
                    || versionCode != SUPPORTED_VERSION_CODE) {
                info("unsupported version; business hooks NOT installed (supports only "
                        + SUPPORTED_VERSION_NAME + " / " + SUPPORTED_VERSION_CODE + ")");
                return;
            }

            ReflectionCache resolved = ReflectionCache.resolve(loader);
            cache = resolved;
            mainHandler = new Handler(Looper.getMainLooper());
            hook(resolved.revokeMethod)
                    .setPriority(10_000)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("x1m-antirecall.revoke")
                    .intercept(this::onRevoke);
            businessHooksInstalled = true;
            info("HOOKS INSTALLED for WeChat " + info.versionName + " (" + versionCode + "): "
                    + resolved.revokeMethod.getDeclaringClass().getName() + '#'
                    + resolved.revokeMethod.getName() + " stage=" + stage
                    + " early=" + loaderId(early) + " runtime=" + loaderId(loader)
                    + " targetClassLoader=" + loaderId(
                            resolved.revokeMethod.getDeclaringClass().getClassLoader()));
        } catch (Throwable error) {
            failure("business hook installation FAILED stage=" + stage
                    + " loader=" + loaderId(loader), error);
        }
    }

    private Object onRevoke(XposedInterface.Chain chain) throws Throwable {
        try {
            String talker = (String) chain.getArg(0);
            long serverId = ((Number) chain.getArg(1)).longValue();
            String nativeReplacement = (String) chain.getArg(3);

            ReflectionCache c = cache;
            Object store = resolveStorage(c);
            if (store == null) {
                info("storage unavailable; native recall passes through serverId=" + serverId);
                return chain.proceed();
            }
            Object original = invoke(c.findMessage, store, talker, serverId);
            if (original == null) {
                info("original row not found serverId=" + serverId + "; native handling");
                return chain.proceed();
            }

            long localId = ((Number) invoke(c.getMsgId, original)).longValue();
            int type = ((Number) invoke(c.getType, original)).intValue();
            int isSend = ((Number) invoke(c.isSend, original)).intValue();
            boolean selfText = isSelfRecallText(nativeReplacement);
            info("revoke candidate localId=" + localId + " serverId=" + serverId
                    + " type=" + type + " isSend=" + isSend + " selfText=" + selfText);

            if (localId == 0) {
                info("original row has localId=0; native handling");
                return chain.proceed();
            }
            if (isSend != 0 || selfText) {
                info("self revoke localId=" + localId + "; native handling preserved");
                return chain.proceed();
            }
            if (isNativeRecallType(type) || type == NOTICE_TYPE) {
                info("already-processed/native notice type=" + type
                        + " localId=" + localId + "; native handling preserved");
                return chain.proceed();
            }

            long createTime = ((Number) invoke(c.getCreateTime, original)).longValue();
            String noticeText = buildRecallNotice(nativeReplacement);
            String key = Integer.toHexString(talker == null ? 0 : talker.hashCode()) + ':' + serverId;
            synchronized (noticeScheduled) {
                if (noticeScheduled.containsKey(key)) {
                    info("duplicate recall event serverId=" + serverId + "; native body still skipped");
                    return null;
                }
                noticeScheduled.put(key, Boolean.TRUE);
                while (noticeScheduled.size() > CACHE_LIMIT) {
                    String eldest = noticeScheduled.keySet().iterator().next();
                    noticeScheduled.remove(eldest);
                }
            }

            // Original message is incoming and still intact. Skip w41.u.c's destructive rewrite.
            info("INCOMING RECALL BLOCKED localId=" + localId + " type=" + type
                    + "; original preserved; notice scheduled");
            final String fTalker = talker;
            final long fLocalId = localId;
            final long fCreateTime = createTime;
            final Handler handler = mainHandler;
            handler.postDelayed(() -> {
                try {
                    insertNotice(c, store, fTalker, fLocalId, createTime, noticeText, key);
                } catch (Throwable error) {
                    failure("notice insertion failed", error);
                }
            }, NOTICE_DELAY_MS);
            return null;
        } catch (Throwable error) {
            failure("revoke interception error; native handling preserved", error);
            return chain.proceed();
        }
    }

    private void insertNotice(ReflectionCache c, Object store, String talker, long localId,
                              long originalCreateTime, String noticeText, String key)
            throws Throwable {
        Object marker = c.messageConstructor.newInstance();
        invoke(c.setTalker, marker, talker);
        invoke(c.setContent, marker, noticeText);
        invoke(c.setType, marker, NOTICE_TYPE);
        invoke(c.setCreateTime, marker,
                Math.max(System.currentTimeMillis(), originalCreateTime + 1));
        invoke(c.setIsSend, marker, 0);
        invoke(c.setStatus, marker, 6);
        invoke(c.setReserved, marker, "x1m-antirecall://locate?localId=" + localId);
        long insertedId = ((Number) invoke(c.insertMessage, store, marker)).longValue();
        if (insertedId > 0) {
            info("NOTICE INSERTED id=" + insertedId + " for original localId=" + localId
                    + " text=" + noticeText);
        } else {
            synchronized (noticeScheduled) {
                noticeScheduled.remove(key);
            }
            info("notice insert returned " + insertedId + " for localId=" + localId
                    + "; original message still preserved");
        }
    }

    /**
     * w41.u.c reads its store through the plugin locator:
     * ((com.tencent.mm.plugin.messenger.foundation.h2) j1.v(c4.class)).Pj() -> g9
     */
    private Object resolveStorage(ReflectionCache c) throws Throwable {
        Object value = storage;
        if (value != null) return value;
        synchronized (this) {
            if (storage != null) return storage;
            Object h2 = invoke(c.pluginGetInstance, null, c.pluginC4Class);
            Object g9 = invoke(findMethod(h2.getClass(), M_H2_GET_STORAGE), h2);
            if (g9 == null) throw new IllegalStateException("Pj() returned null");
            storage = g9;
            info("storage resolved: " + g9.getClass().getName());
            return g9;
        }
    }

    private static boolean isSelfRecallText(String text) {
        if (text == null) return false;
        if (text.startsWith("\u4f60\u5df2\u64a4\u56de") || text.startsWith("\u4f60\u64a4\u56de")
                || text.startsWith("\u6211\u5df2\u64a4\u56de") || text.startsWith("\u6211\u64a4\u56de")) {
            return true;
        }
        String lower = text.toLowerCase();
        return lower.startsWith("you recalled") || lower.startsWith("you unsent")
                || lower.startsWith("i recalled") || lower.startsWith("i unsent");
    }

    private static boolean isNativeRecallType(int type) {
        return type == 268445456 || type == 268445458 || type == 285222674;
    }

    private static String buildRecallNotice(String nativeReplacement) {
        if (nativeReplacement == null || nativeReplacement.isEmpty()) {
            return "\u5bf9\u65b9\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
        }
        for (String phrase : REVOKE_PHRASES) {
            int index = nativeReplacement.indexOf(phrase);
            if (index >= 0) {
                return nativeReplacement.substring(0, index)
                        + "\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
            }
        }
        return "\u5bf9\u65b9\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
    }

    private void info(String message) {
        log(Log.INFO, TAG, message);
    }

    private void failure(String message, Throwable error) {
        log(Log.ERROR, TAG, message, error);
    }

    private static Object invoke(Method method, Object receiver, Object... args) throws Throwable {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... params)
            throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Method value = current.getDeclaredMethod(name, params);
                value.setAccessible(true);
                return value;
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(type.getName() + '#' + name);
    }

    private static Method findMethodByArity(Class<?> type, String name, int arity)
            throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Method m : current.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == arity) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        throw new NoSuchMethodException(type.getName() + '#' + name + '/' + arity);
    }

    private static Map<String, Boolean> boundedSet() {
        return new LinkedHashMap<String, Boolean>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > CACHE_LIMIT;
            }
        };
    }

    private static String loaderId(ClassLoader loader) {
        return loader == null ? "none"
                : loader.getClass().getName() + '@' + Integer.toHexString(System.identityHashCode(loader));
    }

    private static final class ReflectionCache {
        final Method pluginGetInstance;
        final Class<?> pluginC4Class;
        final Constructor<?> messageConstructor;
        final Method findMessage;
        final Method insertMessage;
        final Method revokeMethod;
        final Method isSend;
        final Method getType;
        final Method getMsgId;
        final Method getCreateTime;
        final Method setTalker;
        final Method setContent;
        final Method setType;
        final Method setCreateTime;
        final Method setIsSend;
        final Method setStatus;
        final Method setReserved;

        private ReflectionCache(ClassLoader loader) throws Exception {
            Class<?> messageClass = Class.forName(CLS_MESSAGE, false, loader);
            Class<?> storageClass = Class.forName(CLS_STORAGE, false, loader);
            Class<?> consumerClass = Class.forName(CLS_CONSUMER, false, loader);
            Class<?> envelopeClass = Class.forName(CLS_ENVELOPE, false, loader);
            pluginC4Class = Class.forName(CLS_PLUGIN_C4, false, loader);
            Class<?> pluginFactoryClass = Class.forName(CLS_PLUGIN_FACTORY, false, loader);
            pluginGetInstance = findMethod(pluginFactoryClass, "v", Class.class);

            messageConstructor = messageClass.getDeclaredConstructor();
            messageConstructor.setAccessible(true);

            findMessage = findMethod(storageClass, M_FIND, String.class, long.class);
            if (!messageClass.isAssignableFrom(findMessage.getReturnType())) {
                throw new NoSuchMethodException("U3 return type " + findMessage.getReturnType());
            }
            insertMessage = findMethod(storageClass, M_INSERT, messageClass);
            if (insertMessage.getReturnType() != long.class) {
                throw new NoSuchMethodException("Zb return type " + insertMessage.getReturnType());
            }

            revokeMethod = findMethodByExactSignature(consumerClass, M_REVOKE, envelopeClass);
            isSend = findMethod(messageClass, M_IS_SEND);
            if (isSend.getReturnType() != int.class) {
                throw new NoSuchMethodException("A0 return type " + isSend.getReturnType());
            }
            getType = findMethod(messageClass, "getType");
            getMsgId = findMethod(messageClass, "getMsgId");
            getCreateTime = findMethod(messageClass, "getCreateTime");
            setTalker = findMethod(messageClass, M_SET_TALKER, String.class);
            setContent = findMethod(messageClass, M_SET_CONTENT, String.class);
            setType = findMethod(messageClass, M_SET_TYPE, int.class);
            setCreateTime = findMethod(messageClass, M_SET_CREATE_TIME, long.class);
            setIsSend = findMethod(messageClass, M_SET_IS_SEND, int.class);
            setStatus = findMethod(messageClass, M_SET_STATUS, int.class);
            setReserved = findMethod(messageClass, M_SET_RESERVED, String.class);
        }

        static ReflectionCache resolve(ClassLoader loader) throws Exception {
            return new ReflectionCache(loader);
        }

        private static Method findMethodByExactSignature(Class<?> type, String name,
                                                         Class<?> envelopeClass)
                throws NoSuchMethodException {
            Method match = null;
            for (Method candidate : type.getDeclaredMethods()) {
                Class<?>[] p = candidate.getParameterTypes();
                if (Modifier.isPublic(candidate.getModifiers())
                        && candidate.getReturnType() == void.class
                        && p.length == 6
                        && p[0] == String.class
                        && p[1] == long.class
                        && p[2] == envelopeClass
                        && p[3] == String.class
                        && p[4] == String.class
                        && p[5] == String.class) {
                    if (name.equals(candidate.getName())) {
                        if (match != null) throw new NoSuchMethodException("ambiguous revoke method");
                        match = candidate;
                    }
                }
            }
            if (match == null) throw new NoSuchMethodException(type.getName() + " revoke handler");
            match.setAccessible(true);
            return match;
        }
    }
}
