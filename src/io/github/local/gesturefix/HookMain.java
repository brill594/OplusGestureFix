package io.github.local.gesturefix;

import android.graphics.PointF;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookMain implements IXposedHookLoadPackage {
    private static final String TAG = "OplusGestureFix";
    private static final String TARGET_PKG = "com.android.launcher";

    // Only trim the invisible spring tail once the native return animation is >= 99% complete (alpha <= 0.01)
    private static final float INVISIBLE_TAIL_CUT_PROGRESS = 0.99f;

    private static final Set<Object> sFallbackAnims =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PKG.equals(lpparam.packageName)) {
            return;
        }

        ClassLoader cl = lpparam.classLoader;
        try {
            final Class<?> absHandlerClass = XposedHelpers.findClass(
                    "com.android.quickstep.AbsSwipeUpHandler", cl);
            final Class<?> fallbackHandlerClass = XposedHelpers.findClass(
                    "com.android.quickstep.FallbackSwipeHandler", cl);
            final Class<?> homeAnimFactoryClass = XposedHelpers.findClass(
                    "com.android.quickstep.SwipeUpAnimationLogic$HomeAnimationFactory", cl);
            final Class<?> oplusBaseHandlerClass = XposedHelpers.findClass(
                    "com.oplus.quickstep.gesture.OplusBaseSwipeUpHandler", cl);
            final Class<?> customSpringAnimClass = XposedHelpers.findClass(
                    "com.android.quickstep.util.animation.CustomRectFSpringAnim", cl);
            final Class<?> animTypeClass = XposedHelpers.findClass(
                    "com.android.quickstep.util.animation.CustomRectFSpringAnim$AnimType", cl);
            final Object swipeToHomeType = XposedHelpers.getStaticObjectField(
                    animTypeClass, "SWIPE_TO_HOME");
            final Class<?> gestureStateClass = XposedHelpers.findClass(
                    "com.android.quickstep.GestureState", cl);
            final int stateRecentsScrollingFinished = XposedHelpers.getStaticIntField(
                    gestureStateClass, "STATE_RECENTS_SCROLLING_FINISHED");

            // 1. Eliminate the 500ms blank-screen hang (PagedView.SNAP_MIN_DURATION = 500ms)
            //    when returning HOME via FallbackSwipeHandler.
            XposedHelpers.findAndHookMethod(
                    absHandlerClass,
                    "handleNormalGestureEnd",
                    float.class,
                    boolean.class,
                    PointF.class,
                    boolean.class,
                    boolean.class,
                    boolean.class,
                    boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!fallbackHandlerClass.isInstance(param.thisObject)) {
                                return;
                            }
                            if (isEndTargetHome(param.thisObject)) {
                                clearRecentsScrollBlocker(param.thisObject, stateRecentsScrollingFinished);
                            }
                        }
                    }
            );

            XposedHelpers.findAndHookMethod(
                    oplusBaseHandlerClass,
                    "resetPageScrollState",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (!fallbackHandlerClass.isInstance(param.thisObject)) {
                                return;
                            }
                            if (isEndTargetHome(param.thisObject)) {
                                clearRecentsScrollBlocker(param.thisObject, stateRecentsScrollingFinished);
                                param.setResult(null);
                            }
                        }
                    }
            );

            // 2. Restore ColorOS's own native SWIPE_TO_HOME spring params that FallbackSwipeHandler forgot to apply
            XposedHelpers.findAndHookMethod(
                    oplusBaseHandlerClass,
                    "createAppToHomeAnimation",
                    float.class,
                    PointF.class,
                    homeAnimFactoryClass,
                    boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (!fallbackHandlerClass.isInstance(param.thisObject)) {
                                return;
                            }
                            Object anim = param.getResult();
                            if (anim != null) {
                                XposedHelpers.callMethod(
                                        anim,
                                        "setAnimParamByType",
                                        new Class<?>[]{animTypeClass, boolean.class},
                                        swipeToHomeType,
                                        false
                                );
                                sFallbackAnims.add(anim);
                            }
                        }
                    }
            );

            // 3. Do NOT distort stiffness/damping/MVC at all; only cut the invisible tail
            //    after the native shrink-and-fade animation has reached >= 99% (alpha <= 0.01).
            XposedHelpers.findAndHookMethod(
                    customSpringAnimClass,
                    "onUpdate",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object anim = param.thisObject;
                            if (!sFallbackAnims.contains(anim)) {
                                return;
                            }
                            float progress = XposedHelpers.getFloatField(anim, "mCurrentProgress");
                            if (progress >= INVISIBLE_TAIL_CUT_PROGRESS) {
                                sFallbackAnims.remove(anim);
                                XposedHelpers.callMethod(anim, "skipToEnd");
                            }
                        }
                    }
            );

            XposedBridge.log(TAG + " v1.2.0: hooked " + TARGET_PKG
                    + " (native SWIPE_TO_HOME + tailCut=" + INVISIBLE_TAIL_CUT_PROGRESS + ")");
        } catch (Throwable t) {
            XposedBridge.log(TAG + " v1.2.0: hook failed: " + t);
        }
    }

    private static boolean isEndTargetHome(Object swipeHandler) {
        Object gestureState = XposedHelpers.getObjectField(swipeHandler, "mGestureState");
        if (gestureState == null) {
            return false;
        }
        Object endTarget = XposedHelpers.callMethod(gestureState, "getEndTarget");
        return endTarget != null && "HOME".equals(endTarget.toString());
    }

    private static void clearRecentsScrollBlocker(Object swipeHandler, int stateRecentsScrollingFinished) {
        Object recentsView = XposedHelpers.getObjectField(swipeHandler, "mRecentsView");
        if (recentsView != null) {
            XposedHelpers.callMethod(recentsView, "setOnPageTransitionEndCallback",
                    new Class<?>[]{Runnable.class}, (Object) null);
        }
        Object gestureState = XposedHelpers.getObjectField(swipeHandler, "mGestureState");
        if (gestureState != null) {
            XposedHelpers.callMethod(gestureState, "setState", stateRecentsScrollingFinished);
        }
    }
}
