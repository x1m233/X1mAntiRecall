package com.x1m.wxantirecall;

import android.app.Application;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
    static final String CLS_RENDERER = "com.tencent.mm.ui.chatting.viewitems.un";
    static final String M_RENDERER = "a";
    static final String CLS_RENDER_ITEM = "qm5.d";
    static final String CLS_SPAN = "com.tencent.mm.pluginsdk.ui.span.z0";
    static final String CLS_EVENT = "com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent";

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
    private volatile String lastReason;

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
            if (resolved.rendererMethod != null) {
                hook(resolved.rendererMethod)
                        .setPriority(10_000)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("x1m-antirecall.system-renderer")
                        .intercept(this::onRenderSystemMessage);
            }
            if (resolved.spanOnClick != null) {
                hook(resolved.spanOnClick)
                        .setPriority(10_000)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("x1m-antirecall.native-span-click")
                        .intercept(this::onSpanClick);
            }
            businessHooksInstalled = true;
            info("HOOKS INSTALLED for WeChat " + info.versionName + " (" + versionCode + "): "
                    + resolved.revokeMethod.getDeclaringClass().getName() + '#'
                    + resolved.revokeMethod.getName() + " stage=" + stage
                    + " early=" + loaderId(early) + " runtime=" + loaderId(loader)
                    + " targetClassLoader=" + loaderId(
                            resolved.revokeMethod.getDeclaringClass().getClassLoader())
                    + " locator=" + (resolved.rendererMethod != null && resolved.spanOnClick != null)
                    + (resolved.locatorError == null ? "" : " locatorError=" + resolved.locatorError));
            try {
                getRemotePreferences(RecallConfig.GROUP_CONFIG);
                getRemotePreferences(RecallConfig.GROUP_HISTORY);
                info("remote preferences ready: cfg=" + RecallConfig.GROUP_CONFIG
                        + " history=" + RecallConfig.GROUP_HISTORY);
            } catch (Throwable error) {
                failure("remote preferences unavailable; defaults will be used", error);
            }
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
            long revokeTime = System.currentTimeMillis();
            final String name = RecallConfig.extractName(nativeReplacement);
            SharedPreferences cfg = null;
            try {
                cfg = getRemotePreferences(RecallConfig.GROUP_CONFIG);
            } catch (Throwable error) {
                failure("config prefs unavailable; using defaults", error);
            }
            final boolean noticeEnabled = RecallConfig.isNoticeEnabled(cfg);
            final String template = RecallConfig.readTemplate(cfg);
            final boolean reasonEnabled = RecallConfig.isReasonEnabled(cfg);
            String pickedReason = null;
            if (noticeEnabled && reasonEnabled) {
                List<String> pool = RecallConfig.readReasons(cfg);
                pickedReason = ExcuseGenerator.pick(pool, lastReason);
                lastReason = pickedReason;
                try {
                    cfg.edit().putString(RecallConfig.KEY_LAST_REASON, pickedReason).commit();
                } catch (Throwable ignored) {
                }
            }
            final String noticeText = RecallConfig.renderNotice(name, template, reasonEnabled, pickedReason);
            final String originalText;
            if (type == 1) {
                Object content = invoke(c.getContent, original);
                originalText = content == null ? "" : String.valueOf(content);
            } else {
                originalText = "";
            }
            final RecallRecord record = new RecallRecord();
            record.id = localId + ":" + serverId;
            record.talker = talker == null ? "" : talker;
            record.sender = name;
            record.type = type;
            record.text = originalText;
            record.time = revokeTime;
            record.localId = localId;
            record.serverId = serverId;
            record.noticeOk = false;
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
                    + "; original preserved; noticeEnabled=" + noticeEnabled
                    + " notice=\"" + noticeText + "\"");
            if (!noticeEnabled) {
                appendHistorySafe(record);
                return null;
            }
            final String fTalker = talker;
            final long fLocalId = localId;
            final long fCreateTime = createTime;
            final Handler handler = mainHandler;
            handler.postDelayed(() -> {
                boolean ok = false;
                try {
                    ok = insertNotice(c, store, fTalker, fLocalId, fCreateTime, noticeText, key);
                } catch (Throwable error) {
                    failure("notice insertion failed", error);
                }
                record.noticeOk = ok;
                appendHistorySafe(record);
            }, NOTICE_DELAY_MS);
            return null;
        } catch (Throwable error) {
            failure("revoke interception error; native handling preserved", error);
            return chain.proceed();
        }
    }

    private boolean insertNotice(ReflectionCache c, Object store, String talker, long localId,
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
            return true;
        } else {
            synchronized (noticeScheduled) {
                noticeScheduled.remove(key);
            }
            info("notice insert returned " + insertedId + " for localId=" + localId
                    + "; original message still preserved");
            return false;
        }
    }

    private void appendHistorySafe(RecallRecord record) {
        try {
            SharedPreferences hp = getRemotePreferences(RecallConfig.GROUP_HISTORY);
            boolean ok = HistoryStore.append(hp, record);
            info("HISTORY " + (ok ? "APPENDED" : "APPEND_FAILED") + " id=" + record.id
                    + " sender=" + record.sender + " type=" + record.type
                    + " textLen=" + (record.text == null ? 0 : record.text.length())
                    + " noticeOk=" + record.noticeOk);
        } catch (Throwable error) {
            failure("history append failed id=" + record.id, error);
        }
    }

    /** After WeChat renders a system (type=10000) row, make "一条消息" a native clickable locator. */
    private Object onRenderSystemMessage(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            ReflectionCache c = cache;
            if (c == null || c.rendererMessageField == null) return result;
            Object carrier = c.rendererPayloadField.get(chain.getArg(3));
            if (carrier == null) return result;
            Object message = c.rendererMessageField.get(carrier);
            if (message == null) return result;
            int type = ((Number) invoke(c.getType, message)).intValue();
            if (type != NOTICE_TYPE) return result;
            String text = (String) invoke(c.getContent, message);
            if (text == null) return result;
            int start = text.lastIndexOf(RecallConfig.CLICK_TEXT);
            if (start < 0) return result;
            Object reservedObj = invoke(c.getReserved, message);
            long originalId = parseLocatorId(reservedObj == null ? null : String.valueOf(reservedObj));
            if (originalId <= 0) return result;
            String talker = (String) invoke(c.getTalker, message);
            Object span = c.spanConstructor.newInstance();
            invoke(c.spanSetColorConfig, span, 1);
            invoke(c.spanSetTextBold, span, true);
            invoke(c.spanSetTag, span, new LocatorTarget(talker, originalId));
            SpannableString styled = new SpannableString(text);
            styled.setSpan(span, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            Object tvObj = c.getHolderTextView(chain.getArg(0));
            if (!(tvObj instanceof View)) return result;
            try {
                invoke(c.spanSetContext, span, ((View) tvObj).getContext());
            } catch (Throwable ignored) {
            }
            c.setNeatText(tvObj, styled);
            ((View) tvObj).setClickable(true);
            ((View) tvObj).invalidate();
            long markerId = ((Number) invoke(c.getMsgId, message)).longValue();
            info("locator span applied markerLocalId=" + markerId + " targetLocalId=" + originalId
                    + " start=" + start + " len=" + text.length());
        } catch (Throwable error) {
            failure("system marker renderer failed", error);
        }
        return result;
    }

    private Object onSpanClick(XposedInterface.Chain chain) throws Throwable {
        try {
            ReflectionCache c = cache;
            if (c != null && c.spanGetTag != null) {
                Object tag = invoke(c.spanGetTag, chain.getThisObject());
                if (tag instanceof LocatorTarget) {
                    final LocatorTarget target = (LocatorTarget) tag;
                    info("locator span clicked targetLocalId=" + target.localId
                            + " talkerHash=" + (target.talker == null ? 0 : target.talker.hashCode()));
                    new Handler(Looper.getMainLooper()).post(() -> dispatchNativeLocation(target));
                    return null;
                }
            }
        } catch (Throwable error) {
            failure("span click hook failed", error);
        }
        return chain.proceed();
    }

    private void dispatchNativeLocation(LocatorTarget target) {
        try {
            ReflectionCache c = cache;
            if (c == null || c.eventConstructor == null) return;
            Object event = c.eventConstructor.newInstance();
            Object payload = c.eventPayloadField.get(event);
            c.payloadTalkerField.set(payload, target.talker);
            if (c.payloadMsgTalkerField != null) c.payloadMsgTalkerField.set(payload, target.talker);
            c.payloadLocalIdField.setLong(payload, target.localId);
            invoke(c.eventPublish, event);
            info("native locator dispatched targetLocalId=" + target.localId);
        } catch (Throwable error) {
            failure("native locator dispatch failed", error);
        }
    }

    private static long parseLocatorId(String locator) {
        if (locator == null || !locator.startsWith(RecallConfig.LOCATOR_PREFIX)) return -1L;
        try {
            return Long.parseLong(locator.substring(RecallConfig.LOCATOR_PREFIX.length()));
        } catch (NumberFormatException ignored) {
            return -1L;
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
        final Method getContent;
        final Method getTalker;
        final Method getReserved;

        Method rendererMethod;
        Method spanOnClick;
        Method spanGetTag;
        Method spanSetColorConfig;
        Method spanSetTextBold;
        Method spanSetTag;
        Method spanSetContext;
        Constructor<?> spanConstructor;
        Constructor<?> eventConstructor;
        Field rendererPayloadField;
        Field rendererMessageField;
        Field eventPayloadField;
        Field payloadTalkerField;
        Field payloadMsgTalkerField;
        Field payloadLocalIdField;
        Method eventPublish;
        volatile Field holderTextViewField;
        volatile Method holderTextSetter;
        String locatorError;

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
            getContent = findMethod(messageClass, "j");
            getTalker = findMethod(messageClass, "O0");
            getReserved = findMethod(messageClass, "H0");

            try {
                Class<?> rendererClass = Class.forName(CLS_RENDERER, false, loader);
                Class<?> spanClass = Class.forName(CLS_SPAN, false, loader);
                Class<?> eventClass = Class.forName(CLS_EVENT, false, loader);
                spanConstructor = spanClass.getDeclaredConstructor();
                spanConstructor.setAccessible(true);
                spanOnClick = findMethod(spanClass, "onClick", View.class);
                spanGetTag = findMethod(spanClass, "getTag");
                spanSetColorConfig = findMethod(spanClass, "setColorConfig", int.class);
                spanSetTextBold = findMethod(spanClass, "setTextBold", boolean.class);
                spanSetTag = findMethod(spanClass, "setTag", Object.class);
                spanSetContext = findMethod(spanClass, "setContext", Context.class);

                Method render = findRendererMethod(rendererClass, M_RENDERER, CLS_RENDER_ITEM);
                Field carrier = findField(render.getParameterTypes()[3], "d");
                Field message = findField(carrier.getType(), "b");
                if (!messageClass.isAssignableFrom(message.getType())) {
                    throw new NoSuchFieldException("renderer message field type " + message.getType());
                }
                rendererPayloadField = carrier;
                rendererMessageField = message;

                eventConstructor = eventClass.getDeclaredConstructor();
                eventConstructor.setAccessible(true);
                eventPayloadField = findField(eventClass, "g");
                payloadTalkerField = findField(eventPayloadField.getType(), "a");
                payloadMsgTalkerField = findField(eventPayloadField.getType(), "c");
                payloadLocalIdField = findField(eventPayloadField.getType(), "b");
                eventPublish = findMethod(eventClass, "e");
                rendererMethod = render;
            } catch (Throwable error) {
                locatorError = error.getClass().getSimpleName() + ": " + error.getMessage();
                rendererMethod = null;
                spanOnClick = null;
            }
        }

        static ReflectionCache resolve(ClassLoader loader) throws Exception {
            return new ReflectionCache(loader);
        }

        Object getHolderTextView(Object rowHolder) throws Exception {
            Field f = holderTextViewField;
            if (f == null || !f.getDeclaringClass().isInstance(rowHolder)) {
                synchronized (this) {
                    f = holderTextViewField;
                    if (f == null || !f.getDeclaringClass().isInstance(rowHolder)) {
                        f = findField(rowHolder.getClass(), "b");
                        holderTextViewField = f;
                    }
                }
            }
            return f.get(rowHolder);
        }

        void setNeatText(Object view, CharSequence text) throws Throwable {
            Method m = holderTextSetter;
            if (m == null || !m.getDeclaringClass().isInstance(view)) {
                synchronized (this) {
                    m = holderTextSetter;
                    if (m == null || !m.getDeclaringClass().isInstance(view)) {
                        m = findNeatTextSetter(view.getClass());
                        holderTextSetter = m;
                    }
                }
            }
            try {
                invoke(m, view, text, TextView.BufferType.SPANNABLE, null);
            } catch (Throwable error) {
                if (view instanceof TextView) {
                    ((TextView) view).setText(text, TextView.BufferType.SPANNABLE);
                } else {
                    throw error;
                }
            }
        }

        private static Field findField(Class<?> type, String name) throws NoSuchFieldException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                try {
                    Field value = current.getDeclaredField(name);
                    value.setAccessible(true);
                    return value;
                } catch (NoSuchFieldException ignored) {
                }
            }
            throw new NoSuchFieldException(type.getName() + '#' + name);
        }

        private static Method findRendererMethod(Class<?> type, String name, String itemClassName)
                throws NoSuchMethodException {
            for (Method candidate : type.getDeclaredMethods()) {
                Class<?>[] p = candidate.getParameterTypes();
                if (candidate.getName().equals(name)
                        && candidate.getReturnType() == void.class
                        && p.length == 5
                        && p[4] == String.class
                        && p[3].getName().equals(itemClassName)) {
                    candidate.setAccessible(true);
                    return candidate;
                }
            }
            throw new NoSuchMethodException(type.getName() + " renderer");
        }

        private static Method findNeatTextSetter(Class<?> type) throws NoSuchMethodException {
            for (Class<?> current = type; current != null; current = current.getSuperclass()) {
                for (Method candidate : current.getDeclaredMethods()) {
                    Class<?>[] p = candidate.getParameterTypes();
                    if (candidate.getName().equals("c")
                            && p.length == 3
                            && CharSequence.class.isAssignableFrom(p[0])
                            && p[1] == TextView.BufferType.class
                            && !p[2].isPrimitive()) {
                        candidate.setAccessible(true);
                        return candidate;
                    }
                }
            }
            throw new NoSuchMethodException(type.getName() + " spannable setter");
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

    private static final class LocatorTarget {
        final String talker;
        final long localId;

        LocatorTarget(String talker, long localId) {
            this.talker = talker;
            this.localId = localId;
        }
    }
}
