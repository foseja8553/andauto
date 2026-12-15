# PITWALL Racing 1.1

토레스 J150용 가로형 계기판입니다. 속도, 엔진 회전수, 터보압, 가속 입력을 표시하고 최근 30초의 변화를 다시 볼 수 있습니다.

[Android APK](downloads/pitwall-prototype.apk) · [PC용 ZIP](downloads/pitwall-pc.zip)

![PITWALL Racing 데모 주행](preview/screenshot.png)

## 휴대폰에서 차량 연결하기

1. Android 6 이상 ARM64 휴대폰에 APK를 설치합니다. 1.1은 1.0과 같은 서명 키와 패키지 이름 `com.torquescope.pitwall`을 사용합니다. 기존 0.9와 함께 설치할 수 있습니다.
2. 정차 중에 휴대폰의 블루투스 설정에서 ELM327 호환 Bluetooth Classic SPP 동글을 페어링합니다.
3. **PITWALL Racing → OBD 연결**에서 주변 기기 권한을 허용한 뒤 동글을 선택합니다. 첫 유효 응답이 오면 차량 값이 표시됩니다. 앱을 백그라운드로 보내면 통신이 종료됩니다.

Android System WebView를 최신 상태로 유지하세요. 현재 앱은 휴대폰에서 작동합니다. BLE 전용 동글과 Android Auto 차량 화면 출력은 지원하지 않습니다.

## 주행 화면

- **RPM** 상단 막대의 눈금은 1,000 rpm 단위입니다. 그래프 상한은 8,000 rpm이며 숫자는 수신한 회전수를 표시합니다. 초기화 버튼으로 연결 중 최고 회전수와 기록을 지울 수 있습니다.
- **터보압** 흡기 매니폴드 절대압(Mode 01 PID 0B)에서 대기압(33)을 빼고 100으로 나눠 bar로 표시합니다. 양수는 과급, 음수는 대기압보다 낮은 흡기압입니다. 두 신호 중 하나라도 없거나 흡기압이 2.2초, 대기압이 35초 넘게 갱신되지 않으면 `—`로 표시합니다. 대기압은 30초마다, 흡기압은 최대 초당 4회 조회합니다. 0B의 측정 상한은 절대압 255 kPa입니다. 가로 막대는 −1~+2 bar 범위이며 기준선이 0입니다. 기록 재생 시에도 해당 시점의 터보압을 볼 수 있습니다.
- **가속 입력** 표준 Mode 01의 페달 위치 D·E·F(49, 4A, 4B), 상대 페달 위치(5A), 스로틀 위치(11)를 순서대로 확인합니다. 화면에 표시되는 센서 이름을 확인하세요. 페달의 원시 비율은 차종에 따라 발을 떼도 0%보다 높을 수 있습니다. 실제 차량의 제동 입력은 미지원입니다.
- **통신** Hz는 초당 유효 가속 입력 수, ms는 마지막 입력 요청에서 ELM 응답 수신까지의 시간입니다. 각 값의 갱신이 2.2초 넘게 멈추면 대시로 표시합니다. 속도와 RPM은 페달 요청 사이에 번갈아 읽되 갱신 예정 시각이 이른 쪽을 우선합니다.
- **기록 보기** 10초, 20초, 30초 중 구간을 고르고 재생하거나 슬라이더를 이동하세요. 차량 연결 중 재생을 열어도 실시간 수집은 계속됩니다. 돌아가기를 누르면 최신 값이 표시됩니다. 기록은 메모리에만 보관하며 모드 전환이나 연결 종료 시 초기화합니다.

## PC에서 테스트하기

PC용 ZIP을 풀고 `index.html`을 최신 Chrome 또는 Edge에서 엽니다. 소스 저장소에서는 `preview/index.html`을 엽니다. 인터넷이나 서버가 필요하지 않습니다. PC는 데모 주행으로 시작합니다. 자동 주행에는 가속, 변속, 감속 구간이 포함되며 기록에는 직전 30초의 모의 주행이 채워집니다. **직접 조작**에서 속도·RPM·터보압·가속·제동을 조절할 수 있습니다. PC에서 표시되는 모든 값은 시뮬레이션입니다.

## 빌드 및 검증

Android와 PC는 `preview/`의 계기판을 공유합니다. Android는 내장 WebView에서 로컬 파일을 열고, Java가 Bluetooth SPP 연결과 요청을 관리하며, Rust가 JNI를 통해 OBD 응답을 해석합니다. Barlow ExtraBold Italic은 [SIL Open Font License](preview/OFL.txt)를 따릅니다.

Linux에서 Rust와 ARM64 Android 타깃, JDK 17 이상, SDK 35 및 Build Tools 35.0.0, NDK r27d, Python 3, zip을 설치하세요. `ANDROID_HOME`, `ANDROID_NDK_HOME`, `JAVA_HOME`을 설정한 후 아래 명령을 실행합니다.

```sh
rustup target add aarch64-linux-android
scripts/build-apk.sh
javac -d build/tests app/src/main/java/com/torquescope/{ElmTransport,PollSchedule}.java tests/*.java
java -cp build/tests com.torquescope.ElmTransportTest
java -cp build/tests com.torquescope.PollScheduleTest
```

빌드 스크립트는 로컬 개발용 키를 사용합니다. 같은 설치본을 업데이트하려면 해당 서명 키를 보관하세요. Rust 파싱, Java 전송 및 요청 간격, 브라우저에서 APK에 포함된 화면과 모의 신호 처리, APK 서명과 정렬을 검증했습니다. 토레스 J150과 실제 동글의 PID 지원 범위, 휴대폰에서의 표시 지연은 실차 확인이 필요합니다.
