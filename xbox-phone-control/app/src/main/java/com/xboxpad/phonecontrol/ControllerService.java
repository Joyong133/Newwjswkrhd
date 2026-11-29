package com.xboxpad.phonecontrol;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.GestureDescription.StrokeDescription;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import java.util.Locale;

/**
 * Xbox 컨트롤러로 휴대폰 전체를 조작하는 접근성 서비스.
 *
 * <pre>
 * 왼쪽 스틱  커서 이동            오른쪽 스틱  스크롤
 * A  터치 / 더블탭 / 롱프레스 / 드래그      B  뒤로가기
 * X  홈      Y  알림창              View  최근 앱     Menu  빠른 설정
 * LB/RB 볼륨 -/+    LT 느린 커서    RT 빠른 커서
 * 십자키  페이지 스와이프    L3 더블탭    R3 스크린샷    L3+R3  켜기/끄기
 * </pre>
 */
public class ControllerService extends AccessibilityService
        implements InputManager.InputDeviceListener {

    static volatile ControllerService instance;

    private static final long HOLD_MS = 250;          // A를 이만큼 누르면 "터치 유지(롱프레스/드래그)"로 전환
    private static final int TAP_MS = 40;
    private static final int DRAG_SEG_MS = 60;
    private static final float BASE_SPEED_DP = 650f;   // 스틱 최대 기울기일 때 커서 속도(dp/초)

    private static final int UP = 0, DOWN = 1, LEFT = 2, RIGHT = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private WindowManager wm;
    private InputManager inputManager;

    // 화면/커서
    private CursorView cursorView;
    private WindowManager.LayoutParams cursorParams;
    private boolean cursorAttached;
    private int screenW = 1080, screenH = 1920;
    private float density = 3f;
    private float cx, cy;
    private boolean faded;
    private boolean fadeScheduled;
    private long fadeDeadline;

    // 상태
    private boolean enabled = true;
    private boolean padConnected;
    private volatile float lx, ly, rx, ry, lt, rt;
    private boolean ltKey, rtKey;
    private boolean l3, r3, chordUsed;
    private final boolean[] dpad = new boolean[4];
    private int dpadHeldDir = -1;

    // 루프
    private boolean tickRunning;
    private long lastTick;
    private boolean scrollBusy;
    private long scrollStart, dragStart, cursorAttachedAt;
    private long nextScroll;

    // A 버튼 / 드래그
    private boolean aDown;
    private boolean holdStarted;
    private float aX, aY;
    private boolean dragActive, dragInFlight;
    private StrokeDescription dragStroke;
    private float dragX, dragY;

    // 디버그 (앱 화면의 "컨트롤러 테스트"에 표시)
    private volatile String lastKey = "-";
    private volatile String deviceName = "-";

    private final SparseArray<Profile> profiles = new SparseArray<>();

    /** 컨트롤러마다 다른 축 배치를 자동으로 맞추기 위한 정보. */
    private static final class Profile {
        int rightX = MotionEvent.AXIS_Z, rightY = MotionEvent.AXIS_RZ;
        int leftTrig = MotionEvent.AXIS_LTRIGGER, rightTrig = MotionEvent.AXIS_RTRIGGER;
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            (p, key) -> {
                if (Prefs.KEY_SIZE.equals(key)) {
                    buildCursor();
                    applyState();
                }
            };

    // ------------------------------------------------------------------ 수명주기

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        prefs = Prefs.sp(this);
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        density = getResources().getDisplayMetrics().density;
        refreshScreen();
        cx = screenW / 2f;
        cy = screenH / 2f;

        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                    | AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS;
            if (Build.VERSION.SDK_INT >= 34) info.setMotionEventSources(InputDevice.SOURCE_JOYSTICK);
            setServiceInfo(info);
        }

        inputManager = (InputManager) getSystemService(INPUT_SERVICE);
        inputManager.registerInputDeviceListener(this, handler);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        registerReceiver(screenReceiver, f);

        buildCursor();
        refreshPad();
        applyState();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, 1000);
    }

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refreshScreen();
            applyState();
        }
    };

    /** 1초마다 점검: 커서 창/입력 설정이 시스템에 의해 풀렸거나 동작이 멈췄으면 되살린다. */
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            try {
                long now = SystemClock.uptimeMillis();
                if (scrollBusy && now - scrollStart > 800) scrollBusy = false;
                if (dragInFlight && now - dragStart > 800) {
                    dragInFlight = false;
                    if (dragActive) dragNext();
                }
                if (tickRunning && now - lastTick > 500) tickRunning = false;
                syncMotionSources();
                if (enabled) {
                    if (cursorAttached && cursorView != null && !cursorView.isAttachedToWindow()
                            && now - cursorAttachedAt > 1500) {
                        try { wm.removeView(cursorView); } catch (RuntimeException ignored) { }
                        cursorAttached = false;
                    }
                    attachCursor();
                    if (cursorView != null && cursorView.getAlpha() < 0.6f) cursorView.setAlpha(1f);
                }
            } finally {
                handler.postDelayed(this, 1000);
            }
        }
    };

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        teardown();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        teardown();
        super.onDestroy();
    }

    private void teardown() {
        instance = null;
        handler.removeCallbacksAndMessages(null);
        try { unregisterReceiver(screenReceiver); } catch (RuntimeException ignored) { }
        detachCursor();
        if (inputManager != null) {
            inputManager.unregisterInputDeviceListener(this);
            inputManager = null;
        }
        if (prefs != null) {
            prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        }
        tickRunning = false;
        dragActive = false;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        refreshScreen();
        cx = clamp(cx, 0, screenW - 1);
        cy = clamp(cy, 0, screenH - 1);
        updateCursor();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @SuppressWarnings("deprecation")
    private void refreshScreen() {
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (d == null) return;
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        screenW = m.widthPixels;
        screenH = m.heightPixels;
    }

    // ------------------------------------------------------------------ 컨트롤러 연결 감지

    @Override public void onInputDeviceAdded(int id) { refreshPad(); }
    @Override public void onInputDeviceRemoved(int id) { profiles.remove(id); refreshPad(); }
    @Override public void onInputDeviceChanged(int id) { profiles.remove(id); refreshPad(); }

    private void refreshPad() {
        boolean found = false;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int s = d.getSources();
            if ((s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                found = true;
                deviceName = d.getName();
            }
        }
        if (!found) deviceName = "-";
        padConnected = found;
        applyState();
    }

    /** 감지가 늦거나 실패해도, 컨트롤러 입력이 실제로 들어오면 커서를 보여준다. */
    private void onPadSeen() {
        padConnected = true;
    }

    // ------------------------------------------------------------------ 켜기/끄기

    private void toggleEnabled() {
        enabled = !enabled;
        applyState();
        Toast.makeText(this,
                enabled ? "컨트롤러 조작: 켜짐" : "컨트롤러 조작: 꺼짐 (L3+R3로 다시 켜기)",
                Toast.LENGTH_SHORT).show();
    }

    private void applyState() {
        if (!enabled) {
            releaseEverything();
        }
        syncMotionSources();
        // 켜져 있으면 컨트롤러 연결 감지와 상관없이 항상 커서를 보여준다.
        if (enabled) {
            attachCursor();
            markActivity();
        } else {
            detachCursor();
        }
    }

    /** 꺼져 있을 땐 스틱 입력을 가로채지 않아서 게임 등에 그대로 전달된다. */
    private void syncMotionSources() {
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int want = enabled ? InputDevice.SOURCE_JOYSTICK : 0;
        int needFlags = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                | AccessibilityServiceInfo.FLAG_SEND_MOTION_EVENTS;
        boolean api34 = Build.VERSION.SDK_INT >= 34;
        if ((api34 && info.getMotionEventSources() != want) || (info.flags & needFlags) != needFlags) {
            info.flags |= needFlags;
            if (api34) info.setMotionEventSources(want);
            setServiceInfo(info);
        }
    }

    private void releaseEverything() {
        lx = ly = rx = ry = lt = rt = 0;
        ltKey = rtKey = false;
        for (int i = 0; i < 4; i++) dpad[i] = false;
        dpadHeldDir = -1;
        handler.removeCallbacks(dpadRepeat);
        handler.removeCallbacks(holdRunnable);
        aDown = false;
        if (cursorView != null) cursorView.setPressedState(false);
        if (dragActive && !dragInFlight) dragNext(); // 눌린 채로 남은 터치를 놓아준다
    }

    // ------------------------------------------------------------------ 커서 창

    private void buildCursor() {
        boolean wasAttached = cursorAttached;
        detachCursor();
        int size = Math.round(30f * density * prefs.getFloat(Prefs.KEY_SIZE, 1f));
        cursorView = new CursorView(this, size);
        cursorParams = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        cursorParams.gravity = Gravity.TOP | Gravity.START;
        cursorParams.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        cursorParams.setTitle("XboxPadCursor");
        if (wasAttached) attachCursor();
    }

    private void attachCursor() {
        if (cursorAttached || cursorView == null) return;
        try {
            updateCursorParams();
            wm.addView(cursorView, cursorParams);
            cursorAttached = true;
            cursorAttachedAt = SystemClock.uptimeMillis();
        } catch (RuntimeException e) {
            cursorAttached = false;
        }
    }

    private void detachCursor() {
        if (!cursorAttached || cursorView == null) return;
        try {
            wm.removeView(cursorView);
        } catch (RuntimeException ignored) { }
        cursorAttached = false;
    }

    private void updateCursorParams() {
        cursorParams.x = Math.round(cx - cursorView.hotspot());
        cursorParams.y = Math.round(cy - cursorView.hotspot());
    }

    private void updateCursor() {
        if (!cursorAttached) return;
        updateCursorParams();
        try {
            wm.updateViewLayout(cursorView, cursorParams);
        } catch (RuntimeException ignored) { }
    }

    /** 움직임이 있으면 커서를 또렷하게, 3초 가만히 있으면 흐리게. */
    private void markActivity() {
        if (cursorView == null) return;
        if (faded) {
            faded = false;
            cursorView.setAlpha(1f);
        }
        fadeDeadline = SystemClock.uptimeMillis() + 3000;
        if (!fadeScheduled && Prefs.fade(prefs)) {
            fadeScheduled = true;
            handler.postDelayed(fadeRunnable, 3000);
        }
    }

    private final Runnable fadeRunnable = new Runnable() {
        @Override public void run() {
            long left = fadeDeadline - SystemClock.uptimeMillis();
            if (left > 0) {
                handler.postDelayed(this, left);
                return;
            }
            fadeScheduled = false;
            if (cursorView != null && Prefs.fade(prefs) && !aDown) {
                faded = true;
                cursorView.setAlpha(0.6f);
            }
        }
    };

    // ------------------------------------------------------------------ 입력: 버튼

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        int src = e.getSource();
        boolean fromPad = (src & (InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)) != 0;
        if (!fromPad && !KeyEvent.isGamepadButton(code)) return false;

        // 일부 Xbox 패드는 View/Menu 버튼을 BACK/MENU 키로 보낸다.
        if (fromPad) {
            if (code == KeyEvent.KEYCODE_BACK) code = KeyEvent.KEYCODE_BUTTON_SELECT;
            else if (code == KeyEvent.KEYCODE_MENU) code = KeyEvent.KEYCODE_BUTTON_START;
        }
        if (!isHandledKey(code, fromPad)) return false;

        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        lastKey = KeyEvent.keyCodeToString(e.getKeyCode()) + (down ? " ↓" : " ↑");
        if (e.getDevice() != null) deviceName = e.getDevice().getName();
        onPadSeen();
        return handleButton(code, down, e.getRepeatCount());
    }

    private static boolean isHandledKey(int code, boolean fromPad) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_BUTTON_MODE:
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return fromPad; // 키보드 방향키는 건드리지 않는다
            default:
                return false;
        }
    }

    /** @return true면 이 키를 소비(다른 앱에 전달 안 함) */
    private boolean handleButton(int code, boolean down, int repeat) {
        // L3+R3 동시 입력은 꺼진 상태에서도 동작해야 한다.
        if (code == KeyEvent.KEYCODE_BUTTON_THUMBL || code == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            boolean left = code == KeyEvent.KEYCODE_BUTTON_THUMBL;
            if (left) l3 = down; else r3 = down;
            if (down && l3 && r3) {
                chordUsed = true;
                handler.postDelayed(chordToggle, 1000); // 실수 방지: 1초 동안 함께 누르고 있어야 전환
            } else if (!down) {
                handler.removeCallbacks(chordToggle);
            }
            boolean fireSingle = !down && !chordUsed && enabled;
            if (!l3 && !r3) chordUsed = false;
            if (fireSingle) {
                if (left) doubleTap(cx, cy);
                else performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
            }
            return enabled;
        }
        if (!enabled) return false;

        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A:
                if (down) { if (repeat == 0) aPressed(); } else aReleased();
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
                if (down && repeat == 0) performGlobalAction(GLOBAL_ACTION_BACK);
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_MODE:
                if (down && repeat == 0) performGlobalAction(GLOBAL_ACTION_HOME);
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (down && repeat == 0) performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                return true;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                if (down && repeat == 0) performGlobalAction(GLOBAL_ACTION_RECENTS);
                return true;
            case KeyEvent.KEYCODE_BUTTON_START:
                if (down && repeat == 0) performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
                if (down) adjustVolume(AudioManager.ADJUST_LOWER);
                return true;
            case KeyEvent.KEYCODE_BUTTON_R1:
                if (down) adjustVolume(AudioManager.ADJUST_RAISE);
                return true;
            case KeyEvent.KEYCODE_BUTTON_L2:
                ltKey = down;
                return true;
            case KeyEvent.KEYCODE_BUTTON_R2:
                rtKey = down;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                setDpad(UP, down);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                setDpad(DOWN, down);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                setDpad(LEFT, down);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                setDpad(RIGHT, down);
                return true;
            default:
                return false;
        }
    }

    private final Runnable chordToggle = new Runnable() {
        @Override public void run() {
            if (l3 && r3) toggleEnabled();
        }
    };

    private void adjustVolume(int direction) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am != null) {
            am.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE,
                    AudioManager.FLAG_SHOW_UI);
        }
    }

    // ------------------------------------------------------------------ 입력: 스틱/트리거/십자키(축)

    @Override
    public void onMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) return;
        if (e.getActionMasked() != MotionEvent.ACTION_MOVE) return;
        onPadSeen();
        InputDevice dev = e.getDevice();
        if (dev != null) deviceName = dev.getName();
        Profile p = profileFor(dev);

        lx = e.getAxisValue(MotionEvent.AXIS_X);
        ly = e.getAxisValue(MotionEvent.AXIS_Y);
        rx = e.getAxisValue(p.rightX);
        ry = e.getAxisValue(p.rightY);
        lt = p.leftTrig >= 0 ? e.getAxisValue(p.leftTrig) : 0f;
        rt = p.rightTrig >= 0 ? e.getAxisValue(p.rightTrig) : 0f;

        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        setDpad(LEFT, hx < -0.5f);
        setDpad(RIGHT, hx > 0.5f);
        setDpad(UP, hy < -0.5f);
        setDpad(DOWN, hy > 0.5f);

        if (enabled) ensureTick();
    }

    private Profile profileFor(InputDevice dev) {
        if (dev == null) return new Profile();
        Profile p = profiles.get(dev.getId());
        if (p != null) return p;
        p = new Profile();
        boolean hasRxRy = has(dev, MotionEvent.AXIS_RX) && has(dev, MotionEvent.AXIS_RY);
        if (hasRxRy) {
            // 오른쪽 스틱이 RX/RY → Z/RZ는 트리거일 수 있음
            p.rightX = MotionEvent.AXIS_RX;
            p.rightY = MotionEvent.AXIS_RY;
            p.leftTrig = firstAxis(dev, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_Z);
            p.rightTrig = firstAxis(dev, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, MotionEvent.AXIS_RZ);
        } else {
            p.rightX = MotionEvent.AXIS_Z;
            p.rightY = MotionEvent.AXIS_RZ;
            p.leftTrig = firstAxis(dev, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE, -1);
            p.rightTrig = firstAxis(dev, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, -1);
        }
        profiles.put(dev.getId(), p);
        return p;
    }

    private static boolean has(InputDevice d, int axis) {
        return d.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null;
    }

    private static int firstAxis(InputDevice d, int a, int b, int c) {
        if (has(d, a)) return a;
        if (has(d, b)) return b;
        if (c >= 0 && has(d, c)) return c;
        return -1;
    }

    private boolean ltHeld() { return ltKey || lt > 0.4f; }
    private boolean rtHeld() { return rtKey || rt > 0.4f; }

    // ------------------------------------------------------------------ 십자키

    private void setDpad(int dir, boolean pressed) {
        if (dpad[dir] == pressed) return;
        dpad[dir] = pressed;
        if (!enabled) return;
        if (pressed) {
            dpadAction(dir);
            dpadHeldDir = dir;
            handler.removeCallbacks(dpadRepeat);
            handler.postDelayed(dpadRepeat, 450);
        } else if (dpadHeldDir == dir) {
            dpadHeldDir = -1;
            handler.removeCallbacks(dpadRepeat);
        }
    }

    private final Runnable dpadRepeat = new Runnable() {
        @Override public void run() {
            if (dpadHeldDir >= 0 && dpad[dpadHeldDir] && enabled) {
                dpadAction(dpadHeldDir);
                handler.postDelayed(this, 350);
            }
        }
    };

    /** 십자키: 한 화면 분량 스와이프. 위/아래는 페이지 스크롤, 좌/우는 홈 화면·탭 넘기기. */
    private void dpadAction(int dir) {
        float w = screenW, h = screenH;
        float x = clamp(cx, w * 0.1f, w * 0.9f);
        float y = clamp(cy, h * 0.15f, h * 0.8f);
        switch (dir) {
            case UP:    swipe(x, h * 0.30f, x, h * 0.72f, 260); break; // 손가락 아래로 = 위쪽 내용
            case DOWN:  swipe(x, h * 0.72f, x, h * 0.30f, 260); break;
            case LEFT:  swipe(w * 0.22f, y, w * 0.80f, y, 260); break; // 손가락 오른쪽으로 = 이전 페이지
            case RIGHT: swipe(w * 0.80f, y, w * 0.22f, y, 260); break;
            default: break;
        }
    }

    // ------------------------------------------------------------------ 메인 루프 (커서 이동 + 스크롤)

    private void ensureTick() {
        if (tickRunning) return;
        tickRunning = true;
        lastTick = SystemClock.uptimeMillis();
        handler.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!enabled) { tickRunning = false; return; }
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - lastTick) / 1000f);
            lastTick = now;

            boolean active = stepCursor(dt);
            active |= stepScroll(now);
            if (active) markActivity();
            if (active || aDown) {
                handler.postDelayed(this, 16);
            } else {
                tickRunning = false;
            }
        }
    };

    private boolean stepCursor(float dt) {
        float dz = Prefs.deadzone(prefs);
        float m = (float) Math.hypot(lx, ly);
        if (m < dz) return false;
        float n = Math.min(1f, (m - dz) / (1f - dz));
        float curve = (float) Math.pow(n, 1.8);          // 살짝 기울이면 정밀하게, 끝까지 기울이면 빠르게
        float mod = rtHeld() ? 2.2f : (ltHeld() ? 0.35f : 1f);
        float speed = BASE_SPEED_DP * density * Prefs.speed(prefs) * mod * curve;
        cx = clamp(cx + lx / m * speed * dt, 0, screenW - 1);
        cy = clamp(cy + ly / m * speed * dt, 0, screenH - 1);
        updateCursor();
        return true;
    }

    private boolean stepScroll(long now) {
        float dz = Prefs.deadzone(prefs);
        float m = (float) Math.hypot(rx, ry);
        if (m < dz) return false;
        if (dragActive || scrollBusy || now < nextScroll) return true;

        float n = Math.min(1f, (m - dz) / (1f - dz));
        boolean vertical = Math.abs(ry) >= Math.abs(rx);
        float sign = Math.signum(vertical ? ry : rx); // +: 아래/오른쪽 내용을 보려는 방향 → 손가락은 반대로
        float dist = (40f + 240f * n) * density * prefs.getFloat(Prefs.KEY_SCROLL, 1f);

        float x1, y1, x2, y2;
        if (vertical) {
            float[] r = fit(cy, dist, screenH);
            x1 = x2 = clamp(cx, 8, screenW - 8);
            if (sign > 0) { y1 = r[1]; y2 = r[0]; } else { y1 = r[0]; y2 = r[1]; }
        } else {
            float[] r = fit(cx, dist, screenW);
            y1 = y2 = clamp(cy, 8, screenH - 8);
            if (sign > 0) { x1 = r[1]; x2 = r[0]; } else { x1 = r[0]; x2 = r[1]; }
        }
        scrollBusy = true;
        scrollStart = SystemClock.uptimeMillis();
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        boolean ok = dispatchGesture(
                new GestureDescription.Builder().addStroke(new StrokeDescription(path, 0, 140)).build(),
                new GestureResultCallback() {
                    @Override public void onCompleted(GestureDescription g) {
                        scrollBusy = false;
                        nextScroll = SystemClock.uptimeMillis() + 10;
                    }
                    @Override public void onCancelled(GestureDescription g) {
                        scrollBusy = false;
                        nextScroll = SystemClock.uptimeMillis() + 60;
                    }
                }, handler);
        if (!ok) scrollBusy = false;
        return true;
    }

    /** 중심 c 주변에 길이 dist짜리 선분을 [margin, max-margin] 안에 맞춰 넣는다. */
    private static float[] fit(float c, float dist, float max) {
        float margin = 12f;
        float usable = max - 2 * margin;
        float d = Math.min(dist, usable);
        float lo = c - d / 2f, hi = c + d / 2f;
        if (lo < margin) { hi += margin - lo; lo = margin; }
        if (hi > max - margin) { lo -= hi - (max - margin); hi = max - margin; }
        return new float[]{Math.max(lo, margin), hi};
    }

    // ------------------------------------------------------------------ A 버튼: 탭 / 롱프레스 / 드래그

    private void aPressed() {
        aDown = true;
        holdStarted = false;
        aX = cx;
        aY = cy;
        if (cursorView != null) cursorView.setPressedState(true);
        markActivity();
        ensureTick();
        handler.postDelayed(holdRunnable, HOLD_MS);
    }

    private void aReleased() {
        if (!aDown) return;
        aDown = false;
        handler.removeCallbacks(holdRunnable);
        if (cursorView != null) cursorView.setPressedState(false);
        if (holdStarted) {
            if (dragActive && !dragInFlight) dragNext(); // 마지막 구간을 보내며 손가락 떼기
        } else {
            tap(aX, aY);
        }
    }

    private final Runnable holdRunnable = new Runnable() {
        @Override public void run() {
            if (aDown) {
                holdStarted = true;
                dragBegin(cx, cy);
            }
        }
    };

    private void tap(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new StrokeDescription(p, 0, TAP_MS)).build(), null, null);
        if (cursorView != null) cursorView.pulse();
    }

    private void doubleTap(float x, float y) {
        Path p1 = new Path();
        p1.moveTo(x, y);
        Path p2 = new Path();
        p2.moveTo(x, y);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new StrokeDescription(p1, 0, TAP_MS))
                .addStroke(new StrokeDescription(p2, TAP_MS + 80, TAP_MS))
                .build(), null, null);
        if (cursorView != null) cursorView.pulse();
    }

    private void swipe(float x1, float y1, float x2, float y2, int durationMs) {
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new StrokeDescription(p, 0, durationMs)).build(), null, null);
    }

    private final GestureResultCallback dragCallback = new GestureResultCallback() {
        @Override public void onCompleted(GestureDescription g) {
            dragInFlight = false;
            if (dragActive) dragNext();
        }
        @Override public void onCancelled(GestureDescription g) {
            dragInFlight = false;
            dragActive = false;
        }
    };

    /** 터치를 누른 채로 유지 시작 (그대로 두면 롱프레스, 커서를 움직이면 드래그). */
    private void dragBegin(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        dragStroke = new StrokeDescription(p, 0, DRAG_SEG_MS, true);
        dragX = x;
        dragY = y;
        dragActive = true;
        dragStart = SystemClock.uptimeMillis();
        dragInFlight = dispatchGesture(
                new GestureDescription.Builder().addStroke(dragStroke).build(), dragCallback, handler);
        if (!dragInFlight) dragActive = false;
    }

    /** 다음 구간 전송. A를 이미 놓았다면 마지막 구간(손가락 떼기)을 보낸다. */
    private void dragNext() {
        if (!dragActive || dragStroke == null) return;
        boolean finish = !aDown;
        Path p = new Path();
        p.moveTo(dragX, dragY);
        if (cx != dragX || cy != dragY) p.lineTo(cx, cy);
        StrokeDescription next;
        try {
            next = dragStroke.continueStroke(p, 0, DRAG_SEG_MS, !finish);
        } catch (RuntimeException e) {
            dragActive = false;
            return;
        }
        dragStroke = next;
        dragX = cx;
        dragY = cy;
        if (finish) dragActive = false;
        dragStart = SystemClock.uptimeMillis();
        boolean ok = dispatchGesture(
                new GestureDescription.Builder().addStroke(next).build(), dragCallback, handler);
        dragInFlight = ok && !finish;
        if (!ok) dragActive = false;
    }

    // ------------------------------------------------------------------ 디버그

    /** 앱 화면의 "컨트롤러 테스트" 패널용 텍스트. */
    String debugText() {
        return String.format(Locale.US,
                "Android %d (스틱 %s)%n조작: %s   컨트롤러: %s%n장치: %s%n마지막 버튼: %s%n"
                        + "L스틱  %+.2f %+.2f%nR스틱  %+.2f %+.2f%nLT %.2f   RT %.2f%n"
                        + "커서  %d, %d  (화면 %dx%d)",
                Build.VERSION.SDK_INT, Build.VERSION.SDK_INT >= 34 ? "지원" : "미지원: Android 14 필요",
                enabled ? "켜짐" : "꺼짐", padConnected ? "연결됨" : "감지 안 됨",
                deviceName, lastKey, lx, ly, rx, ry, lt, rt,
                Math.round(cx), Math.round(cy), screenW, screenH);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
