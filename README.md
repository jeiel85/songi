<img src="docs/icon.webp" width="112" align="right" alt="송이송이 아이콘">

# 송이송이 — 새총 슈팅 퍼즐

덩굴에 달린 열매를 새총으로 쏘아 떨어뜨리고, 상자에 쌓인 열매를 합쳐 키워서 손님에게 건네는 게임입니다.

**[소개 페이지](https://jeiel85.github.io/songi/)** · [Play 비공개 테스트 참여](https://play.google.com/apps/testing/com.jeiel85.songi)([테스터 그룹](https://groups.google.com/g/sitdory-tester) 가입 후) · [개인정보처리방침](https://jeiel85.github.io/songi/privacy.html)

| 영어 이름 | 장르 | 기기 | 기술 | 상태 |
|---|---|---|---|---|
| Songi | 새총 슈팅 퍼즐 | Android 8.0 이상 | Kotlin · libGDX | Google Play 비공개 테스트 |

- 패키지: `com.jeiel85.songi` (디버그는 `.debug`). Google Play 비공개 테스트에 올립니다([docs/PLAY_RELEASE.md](docs/PLAY_RELEASE.md)). GitHub에는 소스만 있고 APK는 내지 않습니다.
- 0.2.1까지는 같은 것 셋을 맞추는 흔한 버블 슈터였습니다. 0.3.0에서 규칙·그림·소리·엔진을 모두 새로 만들었습니다([docs/DECISIONS.md](docs/DECISIONS.md)).

![화면](docs/screens.jpg)

## 놀이

- **쏘기**: 새총을 뒤로 당기거나 쏠 곳을 누르고 손을 떼면 열매가 날아갑니다. 벽에 튕깁니다. 같은 열매가 셋 이상 붙으면 떨어지고, 거기 매달린 것도 함께 떨어집니다. 새총 옆의 다음 열매를 누르면 지금 것과 바뀝니다.
- **키우기**: 떨어진 열매는 상자에 쌓입니다. 같은 열매 둘이 닿으면 한 단계 큰 열매 하나가 됩니다(블루베리 → 체리 → 라임 → 귤 → 레몬 → 복숭아 → 배 → 멜론 → 수박). 합치면서 튕겨 오른 열매가 또 닿으면 **연쇄**가 되고, 점수는 연쇄 수만큼 곱해집니다. 수박 둘이 닿으면 덩굴이 통째로 떨어집니다.
- **터뜨리기**: 상자에서 빛나는 큰 열매(복숭아부터)를 누르면 새총에 걸립니다. 쏘면 덩굴에서 터져 둘레를 다 떨어뜨립니다. 손님에게 줄지, 더 키울지, 쏠지 고르는 것이 이 게임의 판단입니다.
- **손님**: 손님이 찾는 열매가 상자에 생기면 바로 건넵니다. 다 건네면 덩굴 아래쪽 줄이 한꺼번에 떨어지고, 손님이 두고 간 **도구** 셋 가운데 하나를 고릅니다(9종, 단계 있음).
- **덩굴**: 가지에 켜진 점이 다 꺼지면 덩굴이 한 줄 내려옵니다. 빨간 줄을 넘으면 끝납니다. 광고를 보고(광고를 없앤 사람은 바로) 한 번 이어 할 수 있습니다.
- **흔들기**: 상자를 흔들어 열매들의 이웃을 바꿉니다. 손님을 보낼 때마다 한 번 채워지고, 광고로 두 번 더 채울 수 있습니다.
- 덩굴의 **벌집**은 어떤 열매와도 합쳐지고, **옹이**는 쏘아서 딸 수 없어 둘레를 떨어뜨려야 합니다.
- **창고**에서 동전으로 영구 강화 5종을 사고, **손님 장부**에 손님 18명을 모읍니다.
- **과제** 30개가 셋씩 걸립니다. 놀던 중에 끝내면 바로 동전을 받고, 새 과제는 그 판이 끝난 뒤에 옵니다.

## 구조

규칙과 화면을 나눈 두 층입니다. 놀이 화면은 규칙(`Run`)이 내놓는 사건(`Event`)만 듣고 그림·소리·진동으로 바꿉니다. 규칙은 화면 없이 시험하고, 봇이 화면 없이 수백 판을 둘 수 있습니다. 안드로이드에 관한 것은 `Host`·`Trade` 인터페이스 너머에 있어, 같은 게임이 PC 창에서도 그대로 돌고 그 창에서 화면을 찍습니다.

| 모듈 / 꾸러미 | 책임 |
| --- | --- |
| `game` `core/Rules.kt` | 균형을 정하는 숫자 전부 |
| `game` `core/Vine.kt` | 덩굴의 벌집 모양 자리, 붙은 무리와 매달리지 않은 것 찾기 |
| `game` `core/Basket.kt` | 상자 안 열매의 물리(구르기, 쌓이기, 닿은 짝 찾기) |
| `game` `core/Run.kt` | 한 번의 장사: 쏘기·합치기·주문·도구 효과, 사건 내놓기 |
| `game` `core/Save.kt`, `Breaks.kt` | 판 사이에 남는 것(기록·창고·장부) / 전면 광고 간격 |
| `game` `core/Goals.kt` | 과제 목록과 세는 법, 놀이를 지켜보며 세기(`Watch`) |
| `game` `core/Bots.kt` | 겨냥 실력이 다른 봇 셋으로 균형 재기 |
| `game` `view/Game.kt` | 어느 화면이 떠 있는지와 그 단추들, 저장 |
| `game` `view/Field.kt`, `Bits.kt` | 놀이 화면과 손맛(멈춤·느림·흔들림), 과즙과 잎 |
| `game` `view/Tasks.kt` | 과제 줄과, 끝냈을 때 내려오는 알림 |
| `game` `view/Ui.kt`, `Kit.kt`, `Ears.kt`, `Words.kt` | 단추와 판 / 그림·글자·도형 / 소리와 음악 / 이름과 설명 |
| `app` | 안드로이드 껍데기, 광고(`shop/Ads.kt`)와 결제(`shop/Shop.kt`) |
| `desktop` | PC 창, 스스로 노는 모습과 모든 화면을 찍는 도구 |

저장(`orchard` SharedPreferences)은 `save`(`2;최고 점수;손님 수;끝낸 판;동전;강화…;손님…`), `run`(하던 판), `goals`(`1;끝냈는지…;걸린 셋;얼마나 했는지`), `sound`, `music`, `feel`입니다. 광고를 없앴는지는 전부터 쓰던 `play`의 `noads`에 그대로 있습니다. 0.2.1까지의 최고 점수(`play`의 `best`)는 점수 셈이 달라 이어 쓰지 않습니다.

## 만들고 확인하기

```powershell
.\gradlew.bat :game:test                       # 규칙과 저장, 봇 순서(아무 데나 < 조금 겨냥 < 잘 겨냥)
.\gradlew.bat :desktop:play                    # PC 창에서 해 보기
.\gradlew.bat :app:assembleDebug
```

- `tools/film.sh <seed> <부터> <까지> <간격> [손님]`, `tools/film.sh pages`: 창 없이 찍어 `build/film/sheet.jpg`로 모읍니다. 먼저 `:desktop:path`를 빌드합니다.
- `.\gradlew.bat :desktop:play --args="monkey <seed> <분>"`: 창 없이 아무 단추나 누르고 아무 데나 끌며 그만큼 논 뒤, 멈추거나 없는 소리를 찾거나 누를 것이 없어지면 마지막에 한 일과 함께 오류로 끝납니다.
- `tools/play.py`: 에뮬레이터에서 처음부터 끝까지 눌러 봅니다. GitHub Actions `check`가 디버그판과 배포판을 나눠 돌립니다.
- 그림: `art/STYLE.md`가 기준이고 `art/new/`가 원본입니다(이미지 생성 도구로 그림). `tools/art.py`가 오려 `assets/gfx`에 넣고, `tools/brush.py`가 단추·판·제목 글자를 만듭니다.
- 소리: `tools/sound.py`가 전부 합성합니다(녹음이나 외부 음원 없음).
- 글꼴: Black Han Sans, Pretendard의 일부(SIL OFL 1.1, `assets/fonts/OFL-*.txt`).

광고는 Google의 시험용 ID라 수익이 없고, `remove_ads` 상품은 아직 등록하지 않았습니다. 진짜로 켜기 전에 할 일은 [BACKLOG.md](BACKLOG.md)에 있습니다.
