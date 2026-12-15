# PITWALL Auto Lab

토레스 J116에서 휴대폰과 Android Auto가 같은 Bluetooth Classic ELM327 세션을 사용할 수 있는지 검증하는 실험판입니다. 기존 PITWALL Racing 1.2와 별도 패키지 `com.torquescope.pitwall.autolab`로 설치됩니다. 두 앱에서 같은 동글에 동시에 연결하지 마세요.

[휴대폰 및 개발 테스트용 APK](downloads/pitwall-auto-lab.apk) · [Google Play 내부 앱 공유용 AAB](downloads/pitwall-auto-lab.aab)

**실차 호환 여부는 아직 미확인입니다.** 개발용 APK를 직접 설치하면 휴대폰에서 연결 상태를 확인할 수 있습니다. 실제 차량의 Android Auto 런처에 표시하려면 Google Play 내부 앱 공유 등 신뢰된 경로를 이용해야 합니다. Android Auto의 ‘알 수 없는 소스’ 설정은 Car App Library 앱에 적용되지 않습니다. Google Play에 업로드하거나 심사를 받은 버전이 아닙니다.

## 어떤 화면이 나오나요?

| 위치 | 표시 내용 |
|---|---|
| 휴대폰 | 기존 레이싱 계기판과 실시간 OBD 표시. Android Auto 연결을 감지하면 짧은 알림이 나오고, 동글 선택 창에 연결 감지 여부가 표시됩니다. |
| 차량에서 Auto Lab 실행 | 연결 대기, 차량 응답 대기, 차량 응답 수신 중 상태. 차량 호스트가 기본 레이아웃을 그립니다. |
| 주차 중 조회 | 조회 시각, 속도, RPM, 기어 단수 또는 기어비, 터보압, 가속 페달 또는 스로틀의 최근 수신값. 수신이 없거나 오래된 값은 대시로 표시합니다. |

조회는 AndroidX의 `ParkedOnlyOnClickListener`로 제한합니다. 앱은 버튼을 눌렀을 때의 값을 고정해서 보여 주며, 15초가 지나거나 신호가 끊기거나 차량 앱 화면을 벗어나면 지웁니다. 주차 여부는 Android Auto 호스트가 판단합니다. 출발 직후에도 남아 있는 값은 조회 시점의 기록입니다. 주행 중 실시간 계기판으로 사용하지 마세요. 휴대폰 데모·직접 조작·기록 재생 데이터는 차량 화면에 보내지 않습니다.

## 연결과 확인 순서

1. 안전하게 주차한 뒤 휴대폰과 동글을 페어링합니다. Android Auto 호환 ARM64 휴대폰과 Bluetooth Classic SPP 동글이 필요합니다.
2. 휴대폰을 차량 또는 [Desktop Head Unit(DHU)](https://developer.android.com/training/cars/testing/dhu)에 연결합니다. 휴대폰의 **PITWALL Auto Lab → OBD 연결**에서 주변 기기 권한을 허용합니다. 동글 선택 창의 **Android Auto 연결 감지**는 휴대폰과 헤드유닛의 연결 상태입니다. 이 단계만으로 앱의 차량 화면 표시를 확인할 수는 없습니다.
3. 동글을 선택하고 휴대폰에 실제 RPM이 표시되는지 확인합니다. 차량 앱 목록에서 **PITWALL Auto Lab**을 엽니다. **차량 응답 수신 중**이 나온 뒤 **주차 중 조회**를 눌러 휴대폰과 비교합니다. 기어가 표시되지 않으면 차량의 PID A4 지원 여부를 확인하세요. 후진 상태는 판별하지 않습니다.
4. 차량의 Auto Lab 화면이 표시된 상태에서 휴대폰 앱을 백그라운드로 보냅니다. 차량에서 다시 조회해 새 시각과 값을 확인합니다. 앱은 두 화면이 모두 닫히면 동글 연결을 종료합니다. 다른 차량 앱으로 전환하는 동안 휴대폰 앱도 닫혀 있었다면 다시 연결하세요.

## 검증 범위와 근거

- [지원 카테고리](https://developer.android.com/training/cars)와 [품질 기준 PC-1, SA-1, IT-1](https://developer.android.com/docs/quality-guidelines/car-app-quality)에 따라 주행 중 애니메이션 계기판이나 WebView 미러링은 제공하지 않습니다. [IoT 기기 상태](https://developer.android.com/training/cars/apps/iot) 템플릿을 이용해 동글 상태를 표시하는 방식은 실험 단계입니다. Google이 이 용도를 해당 카테고리로 인정하는지는 확인되지 않았습니다.
- [Car Hardware API](https://developer.android.com/training/cars/apps/library/car-hardware-api)의 차량별 제공 항목에는 제약이 있습니다. 이 앱의 모든 계측값은 OBD 응답을 사용합니다.
- [실차 테스트 설치 조건](https://developer.android.com/training/cars/testing)과 [내부 앱 공유](https://support.google.com/googleplay/android-developer/answer/9844679)를 참고하세요. AAB는 휴대폰에서 직접 여는 파일이 아닙니다.
- AndroidX TestCarContext와 Robolectric에서 초기 화면, 서비스 생성, 주차 전용 버튼, 고정된 조회값, 신호 누락 및 만료 처리를 검증했습니다. 물리 휴대폰, DHU, J116 순정 헤드유닛과 동글을 이용한 테스트는 수행하지 못했습니다. DHU에서만 `restrict all`로 주행 제한을 모의해 버튼이 차단되는지 확인할 수 있습니다.

## 개발용 빌드

README에 적힌 Rust·Android 도구와 Gradle 8.9를 사용합니다. Auto Lab 전용 의존성 및 매니페스트는 일반 휴대폰 빌드에 포함되지 않습니다.

```sh
gradle :app:testAutoLabUnitTest :app:assembleAutoLab :app:bundleAutoLab
```

기본 출력은 `app/build/outputs/apk/autoLab/app-autoLab.apk` 및 `app/build/outputs/bundle/autoLab/app-autoLab.aab`입니다. 저장소의 배포 파일은 모두 개발용 서명입니다. 로컬 빌드의 AAB는 `jarsigner -verify`로 확인하고 서명이 없으면 다음과 같이 APK와 같은 개발 키로 서명하세요.

```sh
jarsigner -keystore "${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore" \
  -signedjar downloads/pitwall-auto-lab.aab \
  app/build/outputs/bundle/autoLab/app-autoLab.aab androiddebugkey
jarsigner -verify downloads/pitwall-auto-lab.aab
```
