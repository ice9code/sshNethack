# sshNethack

Android용 SSH 기반 **NetHack (`nethack@alt.org`)** 전용 클라이언트입니다.
좁은 스마트폰 화면에서도 80×24 콘솔 기반 NetHack을 쾌적하게 플레이할 수 있도록 설계되었습니다.

## 주요 기능

- **원터치 `nethack@alt.org` (NAO) SSH 접속**: 패스워드리스(`none` / `keyboard-interactive`) SSH 로그인 및 커스텀 서버/개인키(PEM) 프로필 지원
- **TOFU 호스트 키 검증 & 백그라운드 세션 유지**: 최초 접속 시 SHA-256 서버 키 지문 확인 및 Android Foreground Service를 통한 앱 전환(위키 검색 등) 중 연결 유지
- **고정밀 VT100 / xterm-256color 에뮬레이터**:
  - 패킷 분할에 안전한 상태 기반 UTF-8 디코더 (`UTF8graphics` 벽 깨짐 방지)
  - `DECgraphics` (`ESC ( 0`) 박스 드로잉, 대체 스크린(`?1049h`), 스크롤 영역(`DECSTBM` + `RI`), 지연 줄바꿈(80열 스크롤 밀림 방지) 지원
- **좁은 스마트폰 화면 특화 풀스크린 뷰 (`FullScreenReaderOverlay`)**:
  - **상단 고정 HUD (`PinnedHudBar`)**: 던전 맵을 확대해도 최신 메시지와 `--More--` 버튼, HP/Pw/AC/상태이상 경고를 항상 상단에 고정 표시
  - **메시지 로그 풀스크린**: 큰 글씨로 현재 메시지 확인 + 창을 닫지 않고 연속으로 `--More--` 넘기기 + 턴(`T:`) 기록이 포함된 최근 메시지 히스토리
  - **스마트 인벤토리/메뉴 풀스크린**: NetHack 우측 컬럼 오버레이 메뉴에서 좌측 던전 타일 노이즈를 자동 제거하고, 축복/저주(`BLESSED`/`UNCURSED`/`CURSED`) 색상 배지와 원터치 선택 카드 및 수량 선택 제공
  - **24행 전체 텍스트 뷰**: `dgamelaunch` 로비나 `#overview`, 엔딩 덤프를 자동 줄바꿈/가로 스크롤로 열람
- **모바일 최적화 입력 체계**:
  - 한글/예측 입력기 조합 지연을 우회하는 Raw `InputConnection` 단일 키 입력 + 명령어/문장용 `LineInputBar`
  - 8방향 가상 D-Pad (`vi` 키 `hjklyubn` / 숫자패드 `1-9` 전환, `Run` 달리기 토글) 및 스와이프 이동
  - Sticky `Ctrl` / `Meta` 조합키 및 자주 쓰는 NetHack 단축키 바

## 빌드 및 테스트 방법

JDK 17 이상 및 Android SDK (`compileSdk 35`) 환경에서:

```bash
./gradlew testDebugUnitTest assembleDebug
```

빌드된 APK 경로: `app/build/outputs/apk/debug/app-debug.apk`
