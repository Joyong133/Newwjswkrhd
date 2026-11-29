package com.xboxpad.phonecontrol;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/** 설정 화면: 접근성 켜기 안내, 속도 조절, 버튼 배치 설명, 컨트롤러 테스트. */
public class MainActivity extends Activity {

    private static final String MAPPING =
            "왼쪽 스틱  —  커서 이동\n"
            + "A  —  터치  (빠르게 두 번 = 더블 탭 / 길게 = 롱프레스 / 누른 채 스틱 = 드래그)\n"
            + "B  —  뒤로 가기\n"
            + "오른쪽 스틱  —  스크롤 (위·아래·좌·우)\n"
            + "View (⧉)  —  최근 앱 / 전체 탭 보기\n"
            + "X  —  홈\n"
            + "Y  —  알림창\n"
            + "Menu (≡)  —  빠른 설정\n"
            + "십자키  —  한 화면 분량 스와이프 (페이지 넘기기)\n"
            + "LB / RB  —  볼륨 − / +\n"
            + "LT 누르는 동안  —  커서 느리게 (정밀)\n"
            + "RT 누르는 동안  —  커서 빠르게\n"
            + "L3 (왼쪽 스틱 클릭)  —  더블 탭\n"
            + "R3 (오른쪽 스틱 클릭)  —  스크린샷\n"
            + "L3 + R3 1초간 같이 누르기  —  컨트롤러 조작 켜기/끄기";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private TextView statusText;
    private TextView testText;
    private String localKey = "-";
    private String localAxes = "-";
    private float density;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.sp(this);
        density = getResources().getDisplayMetrics().density;

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        root.setPadding(pad, pad, pad, pad * 2);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        // --- 상태 / 켜는 방법
        root.addView(heading("1. 접근성 서비스 켜기"));
        statusText = body("");
        root.addView(statusText);
        root.addView(body("설정 → 접근성 → 설치된 앱 → \"Xbox 패드 컨트롤\" → 사용. "
                + "\"제한된 설정\" 때문에 켜지지 않으면 아래 [앱 정보 열기] → 오른쪽 위 ⋮ → "
                + "\"제한된 설정 허용\"을 누른 뒤 다시 시도하세요."));
        root.addView(button("접근성 설정 열기", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        root.addView(button("앱 정보 열기 (제한된 설정 허용)", v ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())))));

        root.addView(button("배터리 최적화 끄기 (서비스 꺼짐 방지)", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (RuntimeException e) {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            }
        }));

        root.addView(body("[Meta Quest / PC 연결로 켜기] 설정에서 접근성 서비스를 못 켜면, 개발자 모드에서 PC의 adb로:\n"
                + "adb shell settings put secure enabled_accessibility_services "
                + "com.xboxpad.phonecontrol/com.xboxpad.phonecontrol.ControllerService\n"
                + "adb shell settings put secure accessibility_enabled 1"));
        if (android.os.Build.VERSION.SDK_INT < 34) {
            root.addView(body("⚠ 이 기기는 Android " + android.os.Build.VERSION.SDK_INT
                    + "입니다. 스틱(커서 이동·스크롤)은 Android 14 이상에서만 동작하고, 버튼 기능만 사용할 수 있습니다."));
        }

        // --- 설정
        root.addView(heading("2. 조절"));
        root.addView(slider("커서 속도", Prefs.KEY_SPEED, 0.3f, 3.0f, 1.0f));
        root.addView(slider("스크롤 속도", Prefs.KEY_SCROLL, 0.3f, 3.0f, 1.0f));
        root.addView(slider("스틱 데드존 (드리프트 방지)", Prefs.KEY_DEADZONE, 0.05f, 0.40f, 0.15f));
        root.addView(slider("커서 크기", Prefs.KEY_SIZE, 0.6f, 2.5f, 1.0f));
        Switch fade = new Switch(this);
        fade.setText("가만히 있으면 커서 흐리게");
        fade.setChecked(Prefs.fade(prefs));
        fade.setOnCheckedChangeListener((CompoundButton b, boolean on) ->
                prefs.edit().putBoolean(Prefs.KEY_FADE, on).apply());
        fade.setPadding(0, dp(8), 0, dp(8));
        root.addView(fade);

        // --- 컨트롤러 테스트
        root.addView(heading("3. 컨트롤러 테스트"));
        root.addView(body("컨트롤러를 블루투스(또는 USB)로 연결하고 스틱·버튼을 움직여 보세요. "
                + "값이 바뀌면 인식된 것입니다."));
        testText = body("");
        testText.setTypeface(Typeface.MONOSPACE);
        testText.setTextSize(13);
        root.addView(testText);

        // --- 버튼 배치
        root.addView(heading("버튼 배치"));
        root.addView(body(MAPPING));
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            boolean on = isServiceEnabled();
            statusText.setText(on ? "상태: ✅ 켜져 있음 — 컨트롤러를 연결하면 커서가 나타납니다."
                    : "상태: ❌ 꺼져 있음 — 아래 방법으로 접근성 서비스를 켜 주세요.");
            ControllerService s = ControllerService.instance;
            testText.setText(s != null ? s.debugText()
                    : "서비스가 꺼져 있어 앱 화면 안에서만 확인됩니다.\n마지막 버튼: " + localKey
                            + "\n" + localAxes);
            handler.postDelayed(this, 100);
        }
    };

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String mine = new ComponentName(this, ControllerService.class).flattenToString();
        for (String s : enabled.split(":")) {
            if (s.equalsIgnoreCase(mine)) return true;
        }
        return false;
    }

    // 서비스가 꺼진 상태에서 앱 화면 안의 입력만 확인하는 용도
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        localKey = KeyEvent.keyCodeToString(keyCode);
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            localAxes = String.format(Locale.US, "L스틱  %+.2f %+.2f%nZ/RZ  %+.2f %+.2f%nRX/RY  %+.2f %+.2f",
                    e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y),
                    e.getAxisValue(MotionEvent.AXIS_Z), e.getAxisValue(MotionEvent.AXIS_RZ),
                    e.getAxisValue(MotionEvent.AXIS_RX), e.getAxisValue(MotionEvent.AXIS_RY));
        }
        return super.onGenericMotionEvent(e);
    }

    // ------------------------------------------------------------------ UI 도우미

    private int dp(int v) { return Math.round(v * density); }

    private TextView heading(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(18);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(22), 0, dp(6));
        return tv;
    }

    private TextView body(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(14.5f);
        tv.setLineSpacing(0, 1.15f);
        tv.setPadding(0, dp(4), 0, dp(4));
        return tv;
    }

    private Button button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private View slider(String label, String key, float min, float max, float def) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(6), 0, dp(6));
        TextView title = body("");
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        float cur = prefs.getFloat(key, def);
        bar.setProgress(Math.round((cur - min) / (max - min) * 100f));
        title.setText(String.format(Locale.US, "%s: %.2f", label, cur));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                float v = min + (max - min) * p / 100f;
                title.setText(String.format(Locale.US, "%s: %.2f", label, v));
                if (fromUser) prefs.edit().putFloat(key, v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(title);
        box.addView(bar);
        return box;
    }
}
