# Xbox 패드 컨트롤 (Android APK)

Xbox 컨트롤러로 **휴대폰 전체**(홈 화면, 모든 앱)를 마우스처럼 조작하는 앱입니다.
왼쪽 스틱으로 화면에 마우스 커서를 움직이고, A로 터치합니다.

- 필요 조건: **Android 14 이상** (접근성 서비스가 스틱 입력을 받을 수 있는 건 Android 14부터)
- 컨트롤러: Bluetooth 또는 USB로 연결한 Xbox 컨트롤러 (다른 Android 호환 패드도 대부분 동작)

## 설치

1. `dist/XboxPhoneControl.apk`를 휴대폰으로 옮겨 설치 (출처를 알 수 없는 앱 설치 허용 필요)
2. 앱을 열고 **[접근성 설정 열기]** → "Xbox 패드 컨트롤" → 사용
   - 켜지지 않으면 **[앱 정보 열기]** → 오른쪽 위 ⋮ → **제한된 설정 허용** 후 다시 시도
3. 컨트롤러를 연결하면 화면에 커서가 나타납니다

## 버튼 배치

| 입력 | 동작 |
|---|---|
| 왼쪽 스틱 | 커서 이동 |
| **A** | 터치 (빠르게 두 번 = 더블 탭, 길게 = 롱프레스, 누른 채 스틱 = 드래그) |
| **B** | 뒤로 가기 |
| 오른쪽 스틱 | 스크롤 (위·아래·좌·우) |
| **View (⧉)** | 최근 앱 / 전체 탭 보기 |
| **X** | 홈 |
| **Y** | 알림창 |
| **Menu (≡)** | 빠른 설정 |
| 십자키 | 한 화면 분량 스와이프 (페이지 넘기기) |
| LB / RB | 볼륨 − / + |
| LT (누르는 동안) | 커서 느리게 (정밀) |
| RT (누르는 동안) | 커서 빠르게 |
| L3 클릭 | 더블 탭 |
| R3 클릭 | 스크린샷 |
| **L3 + R3 (1초간)** | 컨트롤러 조작 켜기/끄기 (끄면 게임 등에서 패드가 그대로 동작) |

앱 화면에서 커서 속도, 스크롤 속도, 데드존, 커서 크기를 조절할 수 있고 "컨트롤러 테스트"에서 입력이 인식되는지 실시간으로 볼 수 있습니다.

## 동작 원리

접근성 서비스(`ControllerService`) 하나로 동작합니다.

- 버튼: `onKeyEvent`(키 필터)로 받고, 스틱·트리거·십자키 축: Android 14의 `onMotionEvent` + `SOURCE_JOYSTICK`으로 받음
- 커서: `TYPE_ACCESSIBILITY_OVERLAY` 창 (터치를 가로채지 않음)
- 터치/스와이프/드래그: `dispatchGesture`, 뒤로/홈/최근 앱 등: `performGlobalAction`

## 직접 빌드

```bash
export ANDROID_HOME=/path/to/android-sdk   # platforms;android-34, build-tools;34.0.0
./gradlew assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

`app/release.keystore`는 개인 설치용 서명키이며 비밀번호가 `app/build.gradle`에 공개되어 있습니다. 배포용이면 새 키로 바꾸세요.
