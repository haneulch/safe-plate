# SafePlate Android

Kotlin과 Jetpack Compose로 렌더링하는 안드로이드 앱이다. 패키지는 `today.devlab.safeplate`이며 최소 Android 7.0을 지원한다. 번역, 추천 메뉴, 식당과 상품 예시는 웹 원본에서 빌드 시 가져온다. UI 언어와 식이 프로필은 Android Keystore 기반으로 암호화해 기기에 저장한다.

## 로컬 테스트와 빌드

저장소 루트에서 `npm ci`를 실행한다. Android SDK 36과 JDK 17 이상을 설치하고 Android Studio에서 `android`를 연다.

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:bundleRelease
```

APK는 `app/build/outputs/apk/debug`, AAB는 `app/build/outputs/bundle/release`에 생성된다. 운영용 서명을 지정하지 않은 release 번들은 서명되지 않는다. 설정값은 환경변수 또는 Git에서 제외되는 `android/local.properties`에서 읽는다.

| 설정 | 값 |
|---|---|
| SAFEPLATE_SUPABASE_URL | Supabase 프로젝트 HTTPS URL |
| SAFEPLATE_PUBLIC_KEY | 위 프로젝트의 publishable 또는 기존 anon 키 |
| SAFEPLATE_VERSION_CODE | Play의 모든 트랙에서 이미 사용한 값보다 큰 정수 |
| SAFEPLATE_STORE_FILE, SAFEPLATE_KEY_ALIAS | Play에 등록한 업로드 키스토어의 절대 경로와 별칭 |
| SAFEPLATE_STORE_PASSWORD, SAFEPLATE_KEY_PASSWORD | 로컬 서명용 비밀번호. 저장소 암호는 권한을 제한한 파일 경로 SAFEPLATE_STORE_PASSWORD_FILE로도 지정할 수 있다. 키 암호를 생략하면 저장소 암호를 사용한다. |

두 Supabase 설정을 모두 비우면 내장 식당과 바코드 예시로 작동하고 로그인과 통계 전송은 꺼진다. 실서비스용 빌드에는 두 공개 설정을 함께 지정한다. 카메라 없이도 테스트 바코드 `8801234500028`을 입력할 수 있다. 땅콩 알레르기를 선택한 프로필에서는 교차오염 가능성이 표시된다.

## Supabase 초기 구성

1. 새 프로젝트에서 저장소의 `supabase/migrations/0001_safeplate.sql`과 `0002_safeplate_profiles.sql`을 순서대로 검토해 적용한다. 두 테이블 모두 RLS를 켜고 클라이언트 정책을 두지 않는다. 함수의 서버 역할에만 테이블 및 통계용 identity 시퀀스에 필요한 권한이 있어야 한다.
2. Supabase Auth에서 Google 공급자를 활성화한다. Google 웹 OAuth 클라이언트의 승인된 리디렉션 URI에 Supabase 대시보드가 표시하는 콜백 URL을 등록한다. Supabase의 Auth Redirect URLs에는 `today.devlab.safeplate://auth/callback`을 추가한다. 앱은 시스템 브라우저와 PKCE를 사용한다.
3. Edge Function secrets에 `TOUR_API_KEY`와 `MFDS_API_KEY`를 등록한다. 함수는 프로젝트가 제공하는 서버측 secret/service_role 키를 읽는다. 안드로이드 빌드에는 두 공개 설정만 전달한다.
4. 저장소 루트에서 함수를 번들링하고 대상 프로젝트로 배포한다. 기존 Next.js 웹 배포와 독립적이다.

```sh
npm ci
npm run build:edge
node --test serverless/edge.test.mjs
supabase functions deploy safeplate --project-ref <project-ref>
```

| 데이터 | 저장 위치 및 용도 |
|---|---|
| 내 프로필 | 로그인 시에만 `safeplate_profiles`에 사용자 UUID별 한 행으로 동기화한다. 국적, 사용 언어, 질환, 알레르기, 식단, 기타 요청, 온보딩 완료 여부와 수정 시각을 보관한다. 함수가 Supabase Auth에서 확인한 사용자 ID로 조회·저장한다. |
| 익명 선택 통계 | `safeplate_stats`에 온보딩 완료 시 한 행을 추가한다. 선택 코드와 기타 입력 유무, 시간 단위 시각을 저장한다. 이메일, 사용자 ID, 좌표와 기타 입력 원문은 통계에 포함하지 않는다. |
| 식당·바코드 | 함수가 관광공사와 식약처에 조회한다. 사용자별 위치 기록이나 바코드 조회 이력 테이블은 사용하지 않는다. |

## 기존 앱 업데이트

기존 Play 앱 항목, application ID 및 앱 서명 체계를 유지한다. 업로드 키를 분실했고 Play 앱 서명을 사용 중이면 계정 소유자가 새 업로드 인증서(PEM)로 재설정을 요청한다. Google이 새 키를 활성화하면 그 키로 서명한 AAB를 제출할 수 있다. 이전 WebView 또는 TWA에만 저장한 비로그인 프로필은 네이티브 저장소로 자동 이전되지 않는다. 같은 Supabase 프로젝트에 동기화한 프로필은 해당 Google 계정으로 복원할 수 있다.

## 한식도감 제철 추천

Edge Function은 `RDA_FOOD_MONTH_KEY` 또는 기존 `TOUR_API_KEY`를 사용한다. 해당 키에는 [농촌진흥청 농식품 이달의 식재료 목록정보](https://www.data.go.kr/data/15168024/openapi.do) 활용 승인이 필요하다. 함수는 `foodList`로 해당 월 식재료를 조회한다. 앱은 한국 시간 기준 월을 사용하며 처음 실행하거나 조회에 실패하면 [농촌진흥청 농사로 월별 식재료](https://www.nongsaro.go.kr/mfood/kfi/foodMonth/list?menuId=PS03599&month=12&tabCode=1)에서 확인한 내장 목록이나 해당 월의 최근 응답을 사용한다. 추천 메뉴와 도감 라벨은 대표 재료가 일치하는 음식으로 구성한다.

제철 카드에는 월별로 선별한 농촌진흥청 레시피 36개 중 해당 월 식재료와 일치하는 항목을 최대 3개 표시한다. 새 이름에 앱 언어 번역이 없으면 관련 추천을 제외한다. 레시피명, 재료명, 단위 또는 조리 순서 번역이 빠진 카드는 숨기며, 일치하는 카드가 없으면 제철 영역을 숨긴다. API가 빈 목록을 반환해도 이전 추천으로 채우지 않는다. 사진은 공식 API의 대표 이미지를 WebP로 변환해 앱에 포함하며 원본 식별자는 각 레시피의 `photoId`에 기록한다. 재료명·분량·조리 순서는 한국어, 영어, 일본어, 중국어, 아랍어 콘텐츠로 빌드에 포함한다. 레시피 상세의 출처 링크에서 농촌진흥청 원문을 확인할 수 있다.
