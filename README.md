# PITWALL Racing 1.2

토레스 J116 가솔린 1.5 6단 자동변속기 모델용 가로형 계기판입니다. 속도, 기어 단수, 엔진 회전수, 터보압, 가속 입력을 표시하고 최근 30초의 변화를 다시 볼 수 있습니다.

[Android APK](downloads/pitwall-prototype.apk) · [PC용 ZIP](downloads/pitwall-pc.zip)

[Android Auto 실험판과 테스트 방법](ANDROID-AUTO.md) · 차량에서는 동글 상태와 주차 중 조회를 시험할 수 있습니다. 실차 호환 및 Google Play 승인 여부는 미확인입니다.

![PITWALL Racing 데모 주행](preview/screenshot.png)

## 휴대폰에서 차량 연결하기

1. Android 6 이상 ARM64 휴대폰에 APK를 설치합니다. 1.2는 1.1과 같은 서명 키와 패키지 이름 `com.torquescope.pitwall`을 사용합니다. 기존 0.9와 함께 설치할 수 있습니다.
2. 정차 중에 휴대폰의 블루투스 설정에서 ELM327 호환 Bluetooth Classic SPP 동글을 페어링합니다.
3. **PITWALL Racing → OBD 연결**에서 주변 기기 권한을 허용한 뒤 동글을 선택합니다. 첫 유효 응답이 오면 차량 값이 표시됩니다. 앱을 백그라운드로 보내면 통신이 종료됩니다.

Android System WebView를 최신 상태로 유지하세요. 일반판은 휴대폰에서 작동합니다. BLE 전용 동글과 Android Auto 차량 화면 출력은 지원하지 않습니다.

## 화면 비율

[MoTeC C125](https://www.motec.com.au/products/C125)와 [Bosch Motorsport DDU 10](https://www.bosch-motorsport.com/products/displays/display-ddu-10/)의 중앙 기어 표시와 주변 계측값 배치를 참고했습니다. 가로 화면에 맞춰 RPM과 터보압을 위에 두고, 가운데 줄은 속도 **38%**, 기어 **20%**, 페달 **42%**로 정했습니다.

정차 중 오른쪽 위 **화면 비율**을 누르면 속도 폭(30~46%)과 기어 폭(14~24%)을 조절할 수 있습니다. 페달이 나머지 폭을 채웁니다. 좁은 세로 화면에서는 속도와 기어가 윗줄을 나누고 페달은 아래 한 줄을 씁니다. 설정은 기기에 저장됩니다. **기본값**을 누르면 초기 비율로 돌아갑니다.

## J116 기어 표시

KGM J116 취급설명서의 [차량 제원표 38쪽](https://m.kg-mobility.com/kr/service/manual/__icsFiles/afieldfile/2024/06/10/01_1.pdf#page=8)과 [계기판 210쪽](https://m.kg-mobility.com/kr/service/manual/__icsFiles/afieldfile/2024/06/10/04_1.pdf#page=24)을 기준으로 D·M 모드의 1~6단을 표시합니다. 순정 계기판의 단수 표시와 표준 OBD를 통한 데이터 제공 여부는 별개입니다.

- [OBDb의 SAE J1979 신호 정의](https://github.com/OBDb/SAEJ1979/blob/main/signalsets/v3/default.json)를 참고해 Mode 01 PID A4의 지원 플래그에 따라 단수와 기어비를 구분합니다. 둘 다 수신하면 단수 아래에 기어비가 표시됩니다. 기어비만 수신하면 해당 비율만 표시하며 속도나 RPM으로 단수를 추정하지 않습니다.
- P·R·N·D 위치와 진행 방향은 판별하지 않습니다. 후진 시에도 1이 수신될 수 있으므로 변속 위치는 차량 계기판에서 확인하세요. 유효한 값이 없거나 2.2초 넘게 갱신되지 않으면 `—`로 표시합니다.
- 페달 요청 사이에 보조 신호를 한 건씩 조회합니다. 기어 응답 후 최소 350ms를 기다리며 처음부터 신호가 없거나 연속 누락되면 15초 후 재시도합니다. 실제 갱신 주기는 동글과 차량에 따라 달라집니다.

## 주행 화면

- **RPM** 상단 막대의 눈금은 1,000 rpm 단위입니다. 그래프 상한은 8,000 rpm이며 숫자는 수신한 회전수를 표시합니다. 초기화 버튼으로 연결 중 최고 회전수와 기록을 지울 수 있습니다.
- **터보압** 흡기 매니폴드 절대압(Mode 01 PID 0B)에서 대기압(33)을 빼고 100으로 나눠 bar로 표시합니다. 양수는 과급, 음수는 대기압보다 낮은 흡기압입니다. 두 신호 중 하나라도 없거나 흡기압이 2.2초, 대기압이 35초 넘게 갱신되지 않으면 `—`로 표시합니다. 대기압은 30초마다, 흡기압은 최대 초당 4회 조회합니다. 0B의 측정 상한은 절대압 255 kPa입니다. 가로 막대는 −1~+2 bar 범위이며 기준선이 0입니다. 기록 재생 시에도 해당 시점의 터보압을 볼 수 있습니다.
- **가속 입력** 표준 Mode 01의 페달 위치 D·E·F(49, 4A, 4B), 상대 페달 위치(5A), 스로틀 위치(11)를 순서대로 확인합니다. 화면에 표시되는 센서 이름을 확인하세요. 페달의 원시 비율은 차종에 따라 발을 떼도 0%보다 높을 수 있습니다. 실제 차량의 제동 입력은 미지원입니다.
- **통신** Hz는 초당 유효 가속 입력 수, ms는 마지막 입력 요청에서 ELM 응답 수신까지의 시간입니다. 각 값의 갱신이 2.2초 넘게 멈추면 대시로 표시합니다. 보조 신호 중 갱신 예정 시각이 이른 항목을 우선합니다.
- **기록 보기** 10초, 20초, 30초 중 구간을 고르고 재생하거나 슬라이더를 이동하세요. 차량 연결 중 재생을 열어도 실시간 수집은 계속됩니다. 돌아가기를 누르면 최신 값이 표시됩니다. 기록은 메모리에만 보관하며 모드 전환이나 연결 종료 시 초기화합니다.

## PC에서 테스트하기

PC용 ZIP을 풀고 `index.html`을 최신 Chrome 또는 Edge에서 엽니다. 소스 저장소에서는 `preview/index.html`을 엽니다. 인터넷이나 서버가 필요하지 않습니다. PC는 데모 주행으로 시작합니다. 자동 주행에는 가속, 변속, 감속 구간이 포함되며 기록에는 직전 30초의 모의 주행이 채워집니다. **직접 조작**에서 속도·기어(1~6단)·RPM·터보압·가속·제동을 조절할 수 있습니다. PC에서 표시되는 모든 값은 시뮬레이션입니다.

## 빌드 및 검증

Android와 PC는 `preview/`의 계기판을 공유합니다. Android는 내장 WebView에서 로컬 파일을 열고, Java가 Bluetooth SPP 연결과 요청을 관리하며, Rust가 JNI를 통해 OBD 응답을 해석합니다. Barlow ExtraBold Italic은 [SIL Open Font License](preview/OFL.txt)를 따릅니다.

Linux에서 Rust와 ARM64 Android 타깃, JDK 17 이상, SDK 35 및 Build Tools 35.0.0, NDK r27d, Python 3, zip을 설치하세요. `ANDROID_HOME`, `ANDROID_NDK_HOME`, `JAVA_HOME`을 설정한 후 아래 명령을 실행합니다.

```sh
rustup target add aarch64-linux-android
scripts/build-apk.sh
javac -d build/tests app/src/main/java/com/torquescope/{ElmTransport,PollSchedule,Pids}.java tests/*.java
java -cp build/tests com.torquescope.ElmTransportTest
java -cp build/tests com.torquescope.PollScheduleTest
# Node.js, Playwright, Chromium 설치 환경에서 APK 화면 검증
unzip -qo downloads/pitwall-prototype.apk 'assets/*' -d build/verified
CHROMIUM=/usr/bin/chromium node tests/dashboard.cjs
```

빌드 스크립트는 로컬 개발용 키를 사용합니다. 같은 설치본을 업데이트하려면 해당 서명 키를 보관하세요. Rust 파싱, Java 전송 및 요청 간격, 브라우저에서 APK에 포함된 화면과 모의 신호 처리, APK 서명과 정렬을 검증했습니다. 토레스 J116과 실제 동글의 PID 지원 범위, 휴대폰에서의 표시 지연은 실차 확인이 필요합니다.
