# 특이점 개념글 (SingularityReader)

DC인사이드 **특이점이 온다** 마이너 갤러리의 **개념글**과, 아카라이브 **나무위키 실검 채널**(arca.live/b/namuhotnow)을
DC·아카라이브 UI 없이 직접 만든 화면으로 보여 주는 안드로이드 앱입니다.

## 설치
`release/SingularityReader.apk` 를 폰으로 받아 설치하세요 (출처를 알 수 없는 앱 설치 허용 필요, Android 8.0 이상).

## 기능
- 상단 알약 탭으로 **특갤 개념글 / 나무 실검** 전환
- 카드형 목록: 말머리, 제목, 작성자, 시간, 조회·추천·댓글 수, 이미지 여부, 읽은 글 흐리게 표시
- 당겨서 새로고침, 스크롤하면 다음 페이지 자동 로드
- 본문: 텍스트(링크 클릭·길게 눌러 복사), 이미지/움짤(탭하면 확대·핀치 줌), 동영상·외부 콘텐츠는 카드로 열기
- 댓글·답글, 디시콘 표시
- 나무 실검 탭: 전체글 / 개념글 필터
- 다크/라이트 테마 자동

## 동작 방식
- DC: `m.dcinside.com/board/thesingularity?recommend=1` 모바일 페이지를 받아 Jsoup 으로 파싱
- 아카라이브: Cloudflare 보호가 있어 앱 안의 숨은 WebView 로 페이지를 열고 HTML 만 가져와 파싱합니다.
  보안 확인 화면이 뜨면 앱이 그 화면을 보여 주니 직접 확인을 마치면 됩니다 (이후엔 쿠키로 유지).

## 빌드
```
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
./gradlew testReleaseUnitTest -Dlive=true   # DC 실서버 파서 테스트
```
