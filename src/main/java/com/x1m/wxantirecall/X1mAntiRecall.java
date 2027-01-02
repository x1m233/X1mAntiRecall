package com.x1m.wxantirecall;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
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
 * X1mAntiRecall hook entry for WeChat 8.0.80 (3220) and 8.0.81 (3240) domestic builds.
 *
 * Architecture adapted from yylsping/wechat-anti-recall 1.5.0 (MIT). Version mappings:
 *   3220: w41.u#c, g9(U3 find / Zb insert), f9
 *   3240: o61.u#d, j9(S3 find / Dc insert), i9
 *
 * Both versions bind to the runtime Tinker DelegateLastClassLoader. For 3220 the clickable
 * locator decorates the system-message row via the renderer; for 3240 a renderer-independent
 * approach hooks MMNeat7extView text setters and decodes an invisible locator suffix.
 */
public final class X1mAntiRecall extends XposedModule {
    static final String TAG = "X1mAntiRecall";
    static final String TARGET_PACKAGE = "com.tencent.mm";
    static final String MODULE_PACKAGE = "com.x1m.wxantirecall";
    static final int NOTICE_TYPE = 10000;
    static final long NOTICE_DELAY_MS = 800L;
    static final int CACHE_LIMIT = 512;

    static final int LOCATOR_RENDERER = 0;
    static final int LOCATOR_NEAT = 1;

    static final String CLS_SPAN = "com.tencent.mm.pluginsdk.ui.span.z0";
    static final String CLS_EVENT = "com.tencent.mm.autogen.events.ScrollChattingUIConversationListEvent";
    static final String CLS_NEAT = "com.tencent.mm.ui.widget.MMNeat7extView";
    static final String CLS_RENDERER_3220 = "com.tencent.mm.ui.chatting.viewitems.un";
    static final String CLS_RENDER_ITEM_3220 = "qm5.d";

    static final class VersionSpec {
        final String versionName;
        final long versionCode;
        final String consumerClass;
        final String revokeMethodName;
        final String envelopeClass;
        final String messageStorageClass;
        final String findMethodName;
        final String insertMethodName;
        final String messageClass;
        final String pluginFactoryClass;
        final String pluginC4Class;
        final String storageGetterMethod;
        final String isSendMethod;
        final String setTalkerMethod;
        final String setContentMethod;
        final String setCreateTimeMethod;
        final String setTypeMethod;
        final String setIsSendMethod;
        final String setStatusMethod;
        final String setReservedMethod;
        final String getContentMethod;
        final String getTalkerMethod;
        final String getReservedMethod;
        final int locatorMode;

        VersionSpec(String versionName, long versionCode,
                    String consumerClass, String revokeMethodName, String envelopeClass,
                    String messageStorageClass, String findMethodName, String insertMethodName,
                    String messageClass, String pluginFactoryClass, String pluginC4Class,
                    String storageGetterMethod, String isSendMethod,
                    String setTalkerMethod, String setContentMethod, String setCreateTimeMethod,
                    String setTypeMethod, String setIsSendMethod, String setStatusMethod,
                    String setReservedMethod, String getContentMethod, String getTalkerMethod,
                    String getReservedMethod, int locatorMode) {
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.consumerClass = consumerClass;
            this.revokeMethodName = revokeMethodName;
            this.envelopeClass = envelopeClass;
            this.messageStorageClass = messageStorageClass;
            this.findMethodName = findMethodName;
            this.insertMethodName = insertMethodName;
            this.messageClass = messageClass;
            this.pluginFactoryClass = pluginFactoryClass;
            this.pluginC4Class = pluginC4Class;
            this.storageGetterMethod = storageGetterMethod;
            this.isSendMethod = isSendMethod;
            this.setTalkerMethod = setTalkerMethod;
            this.setContentMethod = setContentMethod;
            this.setCreateTimeMethod = setCreateTimeMethod;
            this.setTypeMethod = setTypeMethod;
            this.setIsSendMethod = setIsSendMethod;
            this.setStatusMethod = setStatusMethod;
            this.setReservedMethod = setReservedMethod;
            this.getContentMethod = getContentMethod;
            this.getTalkerMethod = getTalkerMethod;
            this.getReservedMethod = getReservedMethod;
            this.locatorMode = locatorMode;
        }
    }

    static final VersionSpec V3220 = new VersionSpec(
            "8.0.80", 3220L,
            "w41.u", "c", "com.tencent.mm.modelbase.p0",
            "com.tencent.mm.storage.g9", "U3", "Zb", "com.tencent.mm.storage.f9",
            "zp0.j1", "gp3.c4", "Pj",
            "A0", "t1", "a1", "d1", "setType", "j1", "s1", "q1", "j", "O0", "H0",
            LOCATOR_RENDERER);

    static final VersionSpec V3240 = new VersionSpec(
            "8.0.81", 3240L,
            "o61.u", "d", "com.tencent.mm.modelbase.p0",
            "com.tencent.mm.storage.j9", "S3", "Dc", "com.tencent.mm.storage.i9",
            "jr0.i1", "gt3.c4", "ik",
            "C0", "r1", "Y0", "a1", "setType", "i1", "q1", "o1", "j", "N0", "K0",
            LOCATOR_NEAT);

    static final VersionSpec[] SUPPORTED_VERSIONS = {V3220, V3240};

    static VersionSpec findVersionSpec(String versionName, long versionCode) {
        if (versionName == null) return null;
        for (VersionSpec spec : SUPPORTED_VERSIONS) {
            if (spec.versionCode == versionCode && spec.versionName.equals(versionName)) return spec;
        }
        return null;
    }

    static String supportedVersionsSummary() {
        StringBuilder b = new StringBuilder();
        for (VersionSpec s : SUPPORTED_VERSIONS) {
            if (b.length() > 0) b.append(" / ");
            b.append(s.versionName).append(" (").append(s.versionCode).append(')');
        }
        return b.toString();
    }

    private final AtomicBoolean runtimeHooksArmed = new AtomicBoolean(false);
    private boolean businessHooksInstalled;
    private final Map<String, Boolean> noticeScheduled = boundedSet();
    private final ThreadLocal<Boolean> inNeatDecoration = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private volatile boolean mainProcess;
    private volatile ReflectionCache cache;
    private volatile Handler mainHandler;
    private volatile Object storage;
    private volatile String lastReason;
    private volatile Context hostAppContext;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        mainProcess = TARGET_PACKAGE.equals(param.getProcessName());
        if (!mainProcess) return;
        info("module loaded; framework=" + getFrameworkName() + ' ' + getFrameworkVersion()
                + " api=" + getApiVersion() + " supports=" + supportedVersionsSummary());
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
            hostAppContext = appContext;
            PackageInfo info = appContext.getPackageManager().getPackageInfo(TARGET_PACKAGE, 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode() : info.versionCode;
            info("WeChat " + info.versionName + " (" + versionCode + ") detected");
            VersionSpec spec = findVersionSpec(info.versionName, versionCode);
            if (spec == null) {
                info("unsupported version; business hooks NOT installed (supports only "
                        + supportedVersionsSummary() + ")");
                return;
            }

            ReflectionCache resolved = ReflectionCache.resolve(loader, spec);
            cache = resolved;
            mainHandler = new Handler(Looper.getMainLooper());
            hook(resolved.revokeMethod)
                    .setPriority(10_000)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .setId("x1m-antirecall.revoke")
                    .intercept(this::onRevoke);

            if (spec.locatorMode == LOCATOR_RENDERER && resolved.rendererMethod != null) {
                hook(resolved.rendererMethod)
                        .setPriority(10_000)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("x1m-antirecall.system-renderer")
                        .intercept(this::onRenderSystemMessage);
            }
            if (spec.locatorMode == LOCATOR_NEAT && resolved.neatSetters != null) {
                int index = 0;
                for (Method setter : resolved.neatSetters) {
                    hook(setter)
                            .setPriority(10_000)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .setId("x1m-antirecall.neat-setter-" + (index++))
                            .intercept(this::onNeatTextSet);
                }
            }
            if (resolved.spanOnClick != null) {
                hook(resolved.spanOnClick)
                        .setPriority(10_000)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .setId("x1m-antirecall.native-span-click")
                        .intercept(this::onSpanClick);
            }
            businessHooksInstalled = true;
            boolean locatorReady = resolved.spanOnClick != null
                    && (spec.locatorMode == LOCATOR_NEAT ? resolved.neatSetters != null && !resolved.neatSetters.isEmpty()
                    : resolved.rendererMethod != null);
            info("HOOKS INSTALLED for WeChat " + info.versionName + " (" + versionCode + "): "
                    + resolved.revokeMethod.getDeclaringClass().getName() + '#'
                    + resolved.revokeMethod.getName() + " stage=" + stage
                    + " early=" + loaderId(early) + " runtime=" + loaderId(loader)
                    + " targetClassLoader=" + loaderId(
                            resolved.revokeMethod.getDeclaringClass().getClassLoader())
                    + " locator=" + locatorReady
                    + " locatorMode=" + (spec.locatorMode == LOCATOR_NEAT ? "neat" : "renderer")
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

            info("INCOMING RECALL BLOCKED localId=" + localId + " type=" + type
                    + "; original preserved; noticeEnabled=" + noticeEnabled
                    + " notice=\"" + noticeText + "\"");
            if (!noticeEnabled) {
                appendHistorySafe(record);
                return null;
            }
            final String storedNotice;
            if (c.spec.locatorMode == LOCATOR_NEAT) {
                storedNotice = LocatorCodec.encode(noticeText, talker, localId);
            } else {
                storedNotice = noticeText;
            }
            final String fTalker = talker;
            final long fLocalId = localId;
            final long fCreateTime = createTime;
            final Handler handler = mainHandler;
            handler.postDelayed(() -> {
                boolean ok = false;
                try {
                    ok = insertNotice(c, store, fTalker, fLocalId, fCreateTime, storedNotice,
                            noticeText, key);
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
                                 long originalCreateTime, String storedNotice, String visibleNotice,
                                 String key) throws Throwable {
        Object marker = c.messageConstructor.newInstance();
        invoke(c.setTalker, marker, talker);
        invoke(c.setContent, marker, storedNotice);
        invoke(c.setType, marker, NOTICE_TYPE);
        invoke(c.setCreateTime, marker,
                Math.max(System.currentTimeMillis(), originalCreateTime + 1));
        invoke(c.setIsSend, marker, 0);
        invoke(c.setStatus, marker, 6);
        invoke(c.setReserved, marker, RecallConfig.LOCATOR_PREFIX + localId);
        long insertedId = ((Number) invoke(c.insertMessage, store, marker)).longValue();
        if (insertedId > 0) {
            info("NOTICE INSERTED id=" + insertedId + " for original localId=" + localId
                    + " text=" + visibleNotice);
            return true;
        }
        synchronized (noticeScheduled) {
            noticeScheduled.remove(key);
        }
        info("notice insert returned " + insertedId + " for localId=" + localId
                + "; original message still preserved");
        return false;
    }

    private void appendHistorySafe(RecallRecord record) {
        try {
            Context ctx = hostAppContext;
            if (ctx == null) {
                info("HISTORY DISPATCH_FAILED no host context id=" + record.id);
                return;
            }
            // LSPosed API 102 hands the hooked process a read-only RemotePreferences, so the
            // record is forwarded to the module app process which owns a writable history file.
            Intent intent = new Intent(HistoryReceiver.ACTION_APPEND);
            intent.setClassName(MODULE_PACKAGE, MODULE_PACKAGE + ".HistoryReceiver");
            intent.addFlags(0x00000020); // Intent.FLAG_INCLUDE_STOPPED_PACKAGES
            intent.putExtra(HistoryReceiver.EXTRA_ID, record.id);
            intent.putExtra(HistoryReceiver.EXTRA_TALKER, record.talker);
            intent.putExtra(HistoryReceiver.EXTRA_SENDER, record.sender);
            intent.putExtra(HistoryReceiver.EXTRA_TYPE, record.type);
            intent.putExtra(HistoryReceiver.EXTRA_TEXT, record.text);
            intent.putExtra(HistoryReceiver.EXTRA_TIME, record.time);
            intent.putExtra(HistoryReceiver.EXTRA_LOCAL_ID, record.localId);
            intent.putExtra(HistoryReceiver.EXTRA_SERVER_ID, record.serverId);
            intent.putExtra(HistoryReceiver.EXTRA_NOTICE_OK, record.noticeOk);
            ctx.sendBroadcast(intent);
            info("HISTORY DISPATCHED id=" + record.id + " sender=" + record.sender
                    + " type=" + record.type
                    + " textLen=" + (record.text == null ? 0 : record.text.length())
                    + " noticeOk=" + record.noticeOk);
        } catch (Throwable error) {
            failure("history dispatch failed id=" + record.id, error);
        }
    }

    // ----------------------------------------------------------------- 3220 renderer locator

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
            Object tvObj = c.getHolderTextView(chain.getArg(0));
            if (!(tvObj instanceof View)) return result;
            decorateTextView(c, tvObj, text, start, new LocatorTarget(talker, originalId));
            long markerId = ((Number) invoke(c.getMsgId, message)).longValue();
            info("locator span applied markerLocalId=" + markerId + " targetLocalId=" + originalId
                    + " start=" + start + " len=" + text.length());
        } catch (Throwable error) {
            failure("system marker renderer failed", error);
        }
        return result;
    }

    // ----------------------------------------------------------------- 3240 NeatTextView locator

    private Object onNeatTextSet(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            if (Boolean.TRUE.equals(inNeatDecoration.get())) return result;
            Object arg = chain.getArg(0);
            if (!(arg instanceof CharSequence)) return result;
            String raw = arg.toString();
            LocatorCodec.Decoded decoded = LocatorCodec.decode(raw);
            if (decoded == null) return result;
            ReflectionCache c = cache;
            Object view = chain.getThisObject();
            if (c == null || !(view instanceof View)) return result;
            inNeatDecoration.set(Boolean.TRUE);
            try {
                int start = decoded.visible.lastIndexOf(RecallConfig.CLICK_TEXT);
                if (start >= 0) {
                    decorateTextView(c, view, decoded.visible, start,
                            new LocatorTarget(decoded.talker, decoded.localId));
                    info("locator span applied via NeatTextView targetLocalId=" + decoded.localId
                            + " view=" + view.getClass().getName() + " start=" + start
                            + " len=" + decoded.visible.length());
                } else {
                    c.setNeatText(view, decoded.visible);
                    info("locator marker stripped (no clickable phrase) targetLocalId=" + decoded.localId
                            + " view=" + view.getClass().getName());
                }
            } finally {
                inNeatDecoration.set(Boolean.FALSE);
            }
        } catch (Throwable error) {
            failure("neat locator decoration failed", error);
        }
        return result;
    }

    private void decorateTextView(ReflectionCache c, Object tvObj, String text, int start,
                                  LocatorTarget target) throws Throwable {
        Object span = c.spanConstructor.newInstance();
        invoke(c.spanSetColorConfig, span, 1);
        invoke(c.spanSetTextBold, span, true);
        invoke(c.spanSetTag, span, target);
        SpannableString styled = new SpannableString(text);
        styled.setSpan(span, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        try {
            invoke(c.spanSetContext, span, ((View) tvObj).getContext());
        } catch (Throwable ignored) {
        }
        c.setNeatText(tvObj, styled);
        ((View) tvObj).setClickable(true);
        ((View) tvObj).invalidate();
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

    // ----------------------------------------------------------------- helpers

    private Object resolveStorage(ReflectionCache c) throws Throwable {
        Object value = storage;
        if (value != null) return value;
        synchronized (this) {
            if (storage != null) return storage;
            Object h2 = invoke(c.pluginGetInstance, null, c.pluginC4Class);
            Object store = invoke(findMethod(h2.getClass(), c.spec.storageGetterMethod), h2);
            if (store == null) throw new IllegalStateException("storage getter returned null");
            storage = store;
            info("storage resolved: " + store.getClass().getName()
                    + " via " + c.spec.storageGetterMethod + "()");
            return store;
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
        final VersionSpec spec;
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
        List<Method> neatSetters;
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

        private ReflectionCache(ClassLoader loader, VersionSpec spec) throws Exception {
            this.spec = spec;
            Class<?> messageClass = Class.forName(spec.messageClass, false, loader);
            Class<?> storageClass = Class.forName(spec.messageStorageClass, false, loader);
            Class<?> consumerClass = Class.forName(spec.consumerClass, false, loader);
            Class<?> envelopeClass = Class.forName(spec.envelopeClass, false, loader);
            pluginC4Class = Class.forName(spec.pluginC4Class, false, loader);
            Class<?> pluginFactoryClass = Class.forName(spec.pluginFactoryClass, false, loader);
            pluginGetInstance = findMethod(pluginFactoryClass, "v", Class.class);

            messageConstructor = messageClass.getDeclaredConstructor();
            messageConstructor.setAccessible(true);
            findMessage = findMethod(storageClass, spec.findMethodName, String.class, long.class);
            if (!messageClass.isAssignableFrom(findMessage.getReturnType())) {
                throw new NoSuchMethodException(spec.findMethodName + " return type " + findMessage.getReturnType());
            }
            insertMessage = findMethod(storageClass, spec.insertMethodName, messageClass);
            if (insertMessage.getReturnType() != long.class) {
                throw new NoSuchMethodException(spec.insertMethodName + " return type " + insertMessage.getReturnType());
            }
            revokeMethod = findMethodByExactSignature(consumerClass, spec.revokeMethodName, envelopeClass);
            isSend = findMethod(messageClass, spec.isSendMethod);
            if (isSend.getReturnType() != int.class) {
                throw new NoSuchMethodException(spec.isSendMethod + " return type " + isSend.getReturnType());
            }
            getType = findMethod(messageClass, "getType");
            getMsgId = findMethod(messageClass, "getMsgId");
            getCreateTime = findMethod(messageClass, "getCreateTime");
            setTalker = findMethod(messageClass, spec.setTalkerMethod, String.class);
            setContent = findMethod(messageClass, spec.setContentMethod, String.class);
            setType = findMethod(messageClass, spec.setTypeMethod, int.class);
            setCreateTime = findMethod(messageClass, spec.setCreateTimeMethod, long.class);
            setIsSend = findMethod(messageClass, spec.setIsSendMethod, int.class);
            setStatus = findMethod(messageClass, spec.setStatusMethod, int.class);
            setReserved = findMethod(messageClass, spec.setReservedMethod, String.class);
            getContent = findMethod(messageClass, spec.getContentMethod);
            getTalker = findMethod(messageClass, spec.getTalkerMethod);
            getReserved = findMethod(messageClass, spec.getReservedMethod);

            try {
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

                eventConstructor = eventClass.getDeclaredConstructor();
                eventConstructor.setAccessible(true);
                eventPayloadField = findField(eventClass, "g");
                payloadTalkerField = findField(eventPayloadField.getType(), "a");
                payloadMsgTalkerField = findField(eventPayloadField.getType(), "c");
                payloadLocalIdField = findField(eventPayloadField.getType(), "b");
                eventPublish = findMethod(eventClass, "e");

                if (spec.locatorMode == LOCATOR_RENDERER) {
                    Class<?> rendererClass = Class.forName(CLS_RENDERER_3220, false, loader);
                    Method render = findRendererMethod(rendererClass, "a", CLS_RENDER_ITEM_3220);
                    Field carrier = findField(render.getParameterTypes()[3], "d");
                    Field message = findField(carrier.getType(), "b");
                    if (!messageClass.isAssignableFrom(message.getType())) {
                        throw new NoSuchFieldException("renderer message field type " + message.getType());
                    }
                    rendererPayloadField = carrier;
                    rendererMessageField = message;
                    rendererMethod = render;
                } else {
                    Class<?> neatClass = Class.forName(CLS_NEAT, false, loader);
                    List<Method> setters = new ArrayList<>();
                    for (Method m : neatClass.getDeclaredMethods()) {
                        Class<?>[] p = m.getParameterTypes();
                        if (m.getName().equals("b") && p.length == 1
                                && CharSequence.class.isAssignableFrom(p[0])) {
                            m.setAccessible(true);
                            setters.add(m);
                        } else if (m.getName().equals("c") && p.length == 3
                                && CharSequence.class.isAssignableFrom(p[0])
                                && p[1] == TextView.BufferType.class) {
                            m.setAccessible(true);
                            setters.add(m);
                        }
                    }
                    if (setters.isEmpty()) throw new NoSuchMethodException("MMNeat7extView b/c setters not found");
                    neatSetters = setters;
                }
            } catch (Throwable error) {
                locatorError = error.getClass().getSimpleName() + ": " + error.getMessage();
                rendererMethod = null;
                neatSetters = null;
                spanOnClick = null;
            }
        }

        static ReflectionCache resolve(ClassLoader loader, VersionSpec spec) throws Exception {
            return new ReflectionCache(loader, spec);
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
                        && p[5] == String.class
                        && name.equals(candidate.getName())) {
                    if (match != null) throw new NoSuchMethodException("ambiguous revoke method");
                    match = candidate;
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
