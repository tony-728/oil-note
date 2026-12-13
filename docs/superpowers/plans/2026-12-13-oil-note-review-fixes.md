# 주유 메모 v1.2 리뷰 수정 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 영수증 재촬영과 수기 전환에서 기록의 정확성을 보장하고, 장부와 입력 화면을 시스템 다크 모드와 큰 글씨에서도 읽기 쉽게 만든 뒤 새 화면기획·개발설계 HTML에 반영한다.

**Architecture:** OCR 결과의 출처와 확인 상태는 `EntryDraft`와 `SavedStateHandle`에 둔다. `OilNoteViewModel`은 기존 촬영·저장 흐름에서 그 상태를 검증하고, Compose는 확인이 필요한 값과 사용자가 선택할 동작을 표시한다. 화면 색상과 장부 머리글은 별도 작업으로 진행해 입력·저장 변경과 독립적으로 검증한다.

**Tech Stack:** Kotlin 2.0.21, Jetpack Compose, Material 3, Room, 번들 ML Kit 한국어 OCR, JUnit, AndroidX Compose UI Test.

**Spec:** [전체 리뷰와 점수](../../../.unslop-anything/visits/2026-12-13-2314-ledger-and-entry.md), [개발 설계 v1.2](../../../99_문서/개발설계_v1.2.md), [화면 구현 계획 v1.2](../../../99_문서/화면구현계획_v1.2.md).

## Global Constraints

- 최소 지원 버전은 Android 8.0(API 26), 빌드 기준은 JDK 17과 Android SDK Platform 35다. 새 의존성이나 네트워크 권한 없이 구현한다.
- 사진 인식과 장부 저장은 단말에서 처리한다. 사진은 초안의 임시 캐시에 두고 저장 성공이나 폐기 확정 때 정리한다. 저장 실패와 재시도 중에는 원본을 유지한다.
- 수량은 mL, 단가는 0.01원/L, 결제액은 정수 원을 유지한다. `paidOverrideWon=null`은 계산 연동이고 `0L`은 명시적으로 지정한 0원이다. Room 스키마와 집계 규칙은 기존 계약을 따른다.
- 신규 기록은 사용자 저장 동작으로 한 번만 생성한다. 카메라 취소는 직전 초안과 사진을 복원하고, 이미 닫힌 초안의 카메라 결과는 무시한다.
- 펼친 레이아웃 기준은 가용 폭 680dp 이상과 각 칸 320dp 이상이다. 글자 크기나 분할 창 때문에 내용이 맞지 않으면 한 열로 돌아간다. 커버 하단의 추가 버튼, 넓은 창의 목록 머리글 추가 버튼, 원본과 양식의 나란한 배치, 목록의 선택과 스크롤 복원을 유지한다.

## Review Focus

1. 같은 날짜의 다른 영수증을 다시 찍어 총액만 인식해도 이전 OCR 주유량을 확인하기 전에는 저장할 수 없다. 이전 버전에서 만든 초안과 프로세스 재생성도 작업 1의 테스트로 확인한다.
2. 전부 미인식한 사진은 수기 전환 뒤에도 열 수 있다. 이전에 인식한 영수증을 다시 찍은 경우에는 이전 주유량·단가와 미확인 주유일·결제액으로 저장할 수 없다. 원본은 저장 실패와 복원 뒤에도 살아 있고 성공 또는 폐기 뒤에 정리된다. 작업 2.
3. 수기로 선택한 0원이나 계산 연동은 새 OCR 값 때문에 바뀔 수 있는 값이다. 확인창의 뒤로 가기와 프로세스 재생성 뒤에도 사용자의 선택을 기다린다. 작업 3.
4. 다크 모드의 오류, 선택 행, 결제액 배경에서도 문구와 상태를 읽을 수 있다. 작업 4.
5. 월을 가로지르는 긴 주간 범위와 200% 글씨에서도 기간 탐색과 추가 동작이 가능하다. 작업 5.

---

## 기준점과 작업 순서

| 리뷰 항목 | 현재 | 담당 작업과 완료 근거 |
| --- | ---: | --- |
| 작업 동선 | 2/4 | 작업 2–3. 같은 초안에서 사진을 보며 수기 입력하고, 입력 중 촬영으로 전환할 수 있다. |
| 정보 정확성 | 2/4 | 작업 1·3. 값의 출처를 추적하고 이전 OCR 값과 덮어쓰기 전에 확인을 받는다. |
| Android 적합성 | 3/4 | 작업 4. 시스템 다크 모드를 따르고 기본 뒤로 가기와 적응형 배치를 유지한다. |
| 상태와 입력 | 2/4 | 작업 1–3. 취소, 미인식, 재촬영, 복원, 저장 재시도를 각각 검증한다. |
| 접근성 | 3/4 | 작업 1·4–6. 텍스트로 읽히는 확인 상태, 다크 대비, 200% 글씨, TalkBack을 확인한다. |
| 제품 고유성 | 3/4 | 작업 4–5. 녹색 팔레트와 주유 정보의 위계는 살리고 중복 제목을 덜어낸다. |

**총점 기준은 15/24다.** 작업 1 → 2 → 3 순서로 영수증 흐름을 먼저 완성한다. 작업 4 → 5는 독립적으로 검증 가능한 화면 작업이다. 작업 6에서 전체 회귀를 확인하고 작업 7에서 변경된 동작과 검증 범위를 새 버전의 HTML에 남긴다.

## 파일 구조

| 담당 | 파일 |
| --- | --- |
| 초안의 출처와 검증, 화면 상태, 상태 복원 | `frontend/app/src/main/java/kr/oilnote/app/ui/entry/EntryDraft.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/OilNoteUiState.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/OilNoteSavedState.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/receipt/ReceiptReviewState.kt` |
| 촬영·수기 전환·저장, 확인창과 양식 | `frontend/app/src/main/java/kr/oilnote/app/ui/OilNoteViewModel.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/OilNoteApp.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/entry/EntryForm.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/receipt/ReceiptReview.kt` |
| 색상 역할, 장부 머리글, 날짜 선택기의 야간 테마 | `frontend/app/src/main/java/kr/oilnote/app/ui/OilNoteStyle.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/ledger/LedgerScreen.kt`, `frontend/app/src/main/java/kr/oilnote/app/ui/ledger/EntryDetail.kt`, 신규 `frontend/app/src/main/res/values-night/themes.xml` |
| 기존 테스트 확장 | `frontend/app/src/test/java/kr/oilnote/app/ui/entry/EntryDraftTest.kt`, `frontend/app/src/androidTest/java/kr/oilnote/app/ui/ReceiptReviewTest.kt`, `frontend/app/src/androidTest/java/kr/oilnote/app/ui/EntryFormTest.kt`, `frontend/app/src/androidTest/java/kr/oilnote/app/ui/AdaptiveLedgerScreenTest.kt` |
| 새 버전 설계 HTML | 신규 `99_문서/화면기획_v1.3.html`, 신규 `99_문서/개발설계_v1.3.html` |

테스트 명령은 `frontend/`에서 Windows PowerShell로 실행한다. 기기 테스트에는 실행 중인 Android 에뮬레이터나 테스트 기기가 필요하다. 기존 `withUiViewModels`, `ReceiptFixture`, `MemoryLedger`, `TestViewport`를 재사용한다.

### 작업 1. 재촬영에서 이어진 OCR 값의 확인과 저장 차단

**파일.** `EntryDraft.kt`, `OilNoteViewModel.kt`, `OilNoteSavedState.kt`, `OilNoteUiState.kt`, `EntryForm.kt`, `EntryDraftTest.kt`, `ReceiptReviewTest.kt`, `EntryFormTest.kt`.

**인터페이스.** `EntryDraft.volumeSource: ReceiptFieldSource`, `EntryDraft.priceSource: ReceiptFieldSource`. `ReceiptFieldSource`는 `USER_INPUT`, `OCR`, `PREVIOUS_OCR` 세 상태를 가진다. `EntryDraft.withReceipt(candidates: ReceiptCandidates, replaceUserInput: Boolean = false): EntryDraft`가 OCR을 합친다. `EntryDraft.confirmReceiptField(field: EntryField): EntryDraft`와 `UiAction.ConfirmReceiptField(field: EntryField)`는 주유량과 단가의 명시적 확인만 맡는다.

- [ ] **먼저 실패하는 테스트를 작성한다.** 기존 `retakingAPartialReceiptKeepsTheManuallySuppliedPrice`를 `retakingAPartialReceiptRequiresConfirmationOfThePreviousOcrVolume`으로 바꾼다. 첫 인식은 2026-12-10, 60 L, 단가 없음, 109,100원이다. 단가를 수기로 1,819원/L 입력하고, 두 번째 사진에서는 같은 날짜와 109,100원만 읽는다. 수기 단가는 그대로 유지하고 이전 OCR 주유량을 확인하기 전까지 저장 호출이 0인지 검증한다.

  ```kotlin
  assertEquals("1819", retaken.draft.price.text)
  assertEquals("60", retaken.draft.volume.text)
  runOnMain { model.onAction(UiAction.Save) }
  assertEquals(0, ledger.createCalls)
  assertEquals(EntryField.VOLUME, model.state.value.form?.draft?.focusedField)
  runOnMain {
      model.onAction(UiAction.ConfirmReceiptField(EntryField.VOLUME))
      model.onAction(UiAction.Save)
  }
  val stored = await(model) { it.form == null && it.selected != null }.selected!!
  assertEquals(60_000L, stored.volumeMl)
  assertEquals(181_900L, stored.unitPriceHundredths)
  assertEquals(109_100L, stored.paidOverrideWon)
  assertEquals(1, ledger.createCalls)
  ```

  `EntryDraftTest`의 `previousOcrPriceRequiresConfirmationEvenWhenVolumeWasReadAgain`은 1,819원/L를 이전 OCR로 두고 새 58 L와 합쳐 주유량은 `OCR`, 단가는 `PREVIOUS_OCR`, `evaluate().entry == null`을 확인한다. 단가를 1,825로 편집하면 다시 저장 가능해야 한다. `ReceiptReviewTest`의 `restoringLegacyReceiptDraftRequiresConfirmationOfUnlabeledOcrFields`는 저장된 form Bundle에서 두 출처 키를 빼고 복원해 값이 남고 저장이 막히는지 확인한다. `EntryFormTest`의 `carriedVolumeHasNamedConfirmation`은 `이전 사진에서 읽은 값입니다`와 `이 주유량 확인`을 읽고 동작시킬 수 있는지 확인한다.

- [ ] **실패를 확인한다.** `.\gradlew.bat :app:testDebugUnitTest --tests "kr.oilnote.app.ui.entry.EntryDraftTest"`와 `.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=kr.oilnote.app.ui.ReceiptReviewTest,kr.oilnote.app.ui.EntryFormTest"`를 실행한다. 기존 코드에서 저장 호출이 1회가 되는 것을 새 단언으로 먼저 포착한다. 새 인터페이스를 사용하는 단언은 해당 선언을 추가한 뒤 본문 구현 전에 한 번 더 실행한다.
- [ ] **출처를 합치고 저장을 검증한다.** 필드별로 새 인식값은 `OCR`, 새 인식이 없고 이전 출처가 `OCR` 또는 `PREVIOUS_OCR`이면 값은 유지하고 `PREVIOUS_OCR`로 둔다. 사용자가 입력하거나 확인한 값은 `replaceUserInput = false`일 때 유지한다. 값이 처음부터 비어 있으면 기존 필수 입력 검증을 적용한다. 실제 텍스트 변경과 제안 선택은 `USER_INPUT`으로 기록하고 커서 이동만으로는 확인을 해제하지 않는다. `evaluate()`에서 값이 유효해도 `PREVIOUS_OCR`이면 해당 필드에 오류를 반환해 기존 첫 오류 초점·저장 흐름을 사용한다. 날짜와 결제액의 미인식 확인 규칙을 유지한다. 사용자가 명시적으로 선택한 날짜·결제액은 이 단계에서 보존한다.
- [ ] **출처를 저장하고 안내한다.** form Bundle에 `volumeSource`, `priceSource`를 기록한다. 키가 없는 이전 영수증 초안은 사진이 있고 해당 값이 비어 있지 않으면 `PREVIOUS_OCR`로 복원하고, 일반 수기 초안은 `USER_INPUT`으로 복원한다. 필드 옆에 `이전 사진에서 읽은 값입니다`와 `이 주유량 확인` 또는 `이 단가 확인`을 표시한다. 유효한 값의 명시적 확인과 입력 수정이 각각 기존 초안에서 동작하도록 한다.
- [ ] **같은 JVM·기기 테스트를 재실행한다.** 전부 통과해야 한다. 기존 날짜·결제액 누락, 촬영 취소, 저장 실패 재시도 테스트도 같은 클래스에서 통과해야 한다.
- [ ] **이 작업 파일만 커밋한다.** `git diff --cached --name-only`로 파일을 확인한 뒤 `git commit -m "Require confirmation for carried receipt fields"`를 실행한다.

### 작업 2. 영수증 원본을 유지한 채 수기로 입력

**파일.** `ReceiptReviewState.kt`, `OilNoteUiState.kt`, `OilNoteViewModel.kt`, `ReceiptReview.kt`, `ReceiptReviewTest.kt`, `EntryFormTest.kt`.

**인터페이스.** `ReceiptStage.MANUAL`은 원본이 연결된 수기 모드다. `UiAction.ManualEntry`는 `FAILED`에서 이 모드로 전환한다. `ReceiptReviewState.photo: String?`를 기존 커버 미리보기와 넓은 창의 원본 영역에서 사용한다. 접근 불가능한 파일은 기존 `UiAction.CheckPhoto(uri: String)` 경로로 처리한다.

- [ ] **먼저 실패하는 테스트를 작성한다.** `failedReceiptRemainsAvailableThroughManualSaveRetry`에서 빈 OCR 결과로 실패시킨 뒤 `ManualEntry`를 보내고 다음 단언을 추가한다.

  ```kotlin
  assertEquals(failed.draft.id, manual.draft.id)
  assertEquals(failed.receipt.photo, manual.receipt.photo)
  assertTrue(manual.inputEnabled)
  assertEquals(EntryField.VOLUME, manual.draft.focusedField)
  assertTrue(camera.hasFile(failed.receipt.photo!!))
  ```

  같은 테스트에서 33.58 L, 1,489원/L, 실제액 50,000원을 입력한다. 첫 저장 실패 뒤 같은 URI를 유지하고, 다음 저장 성공 후 `paidOverrideWon == 50_000L`, `entries.value.size == 1`, 임시 파일 삭제를 확인한다. `manualReceiptPhotoSurvivesRecreationAndIsRemovedOnDiscard`는 `restoredHandle` 뒤 같은 URI가 살아 있고 뒤로 가기 → 폐기 확인 뒤 파일이 정리되는지 검증한다. `EntryFormTest`에는 실패 화면에서 `직접 입력`을 누른 뒤 `field-VOLUME`을 편집하고 `영수증 보기`를 다시 열 수 있는 테스트를 둔다.

- [ ] **작업 1의 기기 테스트 명령으로 실패를 확인한다.** 기존 코드에서 `ManualEntry` 이후 원본 URI가 `null`인 단언이 실패해야 한다.
- [ ] **수기 모드와 파일 유실 경로를 구현한다.** `FAILED`인 초안에서 사용자 동작으로 전환할 때 동일한 URI와 펼침 상태를 보존하고 편집과 저장을 다시 허용한다. 기존 수기 추천 조건에는 `MANUAL`을 포함한다. 인식 실패 문구와 `직접 입력` 버튼은 전환 뒤 사라지고 재촬영은 가능하다. 파일이 실제로 사라졌다면 기존 안내와 URI 제거 경로를 사용하며, 초안 숫자와 확인 상태는 유지한다. 저장 성공·폐기·새 사진 교체의 기존 정리 경로를 재사용한다.
- [ ] **재촬영이 전부 실패해도 직전 OCR 값을 다시 확인하게 한다.** `failedRetakeCannotSavePreviousOcrDuringManualFallback`에서 정상 OCR → 전부 미인식 → 수기 전환 → 저장을 시도하고 저장 호출이 0회인지 확인한다. 새 사진이 성공적으로 생성되는 시점에 이전 수량·단가 OCR 상태를 `PREVIOUS_OCR`로 전환하고, 이전 검토에서 날짜와 결제액을 사용자가 선택하지 않았다면 재확인이 필요하도록 초기화한다. 카메라 취소 시에는 이전 상태가 유지된다.
- [ ] **같은 기기 테스트를 재실행한다.** 수기 입력, 원본 열기, 취소, 복원, 재시도가 통과해야 한다. 원본 정리는 비동기 완료를 `awaitCondition`으로 확인한다.
- [ ] **이 작업 파일만 커밋한다.** `git commit -m "Keep the receipt available during manual entry"`.

### 작업 3. 입력 중에도 촬영 버튼을 유지하고 덮어쓰기는 선택 받기

**파일.** `EntryDraft.kt`, `EntryForm.kt`, `OilNoteApp.kt`, `OilNoteViewModel.kt`, `OilNoteUiState.kt`, `OilNoteSavedState.kt`, `ReceiptReviewState.kt`, `ReceiptReview.kt`, `ReceiptReviewTest.kt`, `EntryFormTest.kt`.

**인터페이스.** `EntryDraft.hasReceiptReplacement(candidates: ReceiptCandidates): Boolean`이 수기 값과 새 인식값의 충돌을 감지한다. `ReceiptStage.AWAITING_REPLACEMENT`와 `ReceiptReviewState.pendingCandidates: ReceiptCandidates? = null`이 결정 대기 상태를 표현한다. `UiAction.ResolveReceiptReplacement(useReceiptValues: Boolean)`은 작업 1의 `withReceipt`를 호출한다.

- [ ] **먼저 실패하는 테스트를 작성한다.** `EntryFormTest.dirtyManualDraftKeepsReceiptActionInPlace`에서 첫 입력 전 `영수증 촬영`의 위치를 찍고 `field-VOLUME`에 `33.58`을 넣은 뒤 같은 버튼 노드가 같은 위치에 있으며 활성 상태인지 확인한다. `ReceiptReviewTest.dirtyDraftAppliesConflictingOcrOnlyAfterChoosing`은 수기 33.58 L에 새 인식 58 L를 넣어 선택 대기와 다음 결과를 검증한다.

  ```kotlin
  assertEquals("33.58", waiting.draft.volume.text)
  runOnMain { model.onAction(UiAction.Save) }
  assertEquals(0, ledger.createCalls)
  runOnMain { model.onAction(UiAction.ResolveReceiptReplacement(useReceiptValues = true)) }
  assertEquals("58", model.state.value.form?.draft?.volume?.text)
  assertEquals(0, ledger.createCalls)
  ```

  `preservingManualInputsKeepsZeroAndFillsBlankFields`는 실제액 0원, 비어 있는 단가에 1,489원/L와 50,000원이 인식됐을 때 `입력값 유지` 뒤 실제액은 0원, 단가는 1,489원/L인지 확인한다. `pendingReplacementRestoresAndBackKeepsLinkedPayment`은 사용자가 선택한 계산 연동에 새 총액이 인식되면 저장이 막히고, 복원 후 기존 값을 유지하면 연동이 계속되는지 검증한다. `sameNumericAmountAndCanceledCaptureKeepManualDraft`에서는 `33.580`과 33.58 L가 같은 양일 때 선택창이 뜨지 않으며, 별도 촬영 취소로 기존 초안 텍스트와 커서가 유지되는지 확인한다.

- [ ] **작업 1의 기기 테스트 명령으로 실패를 확인한다.** 현재 양식에서는 수기 편집 뒤 카메라 버튼이 사라지고 ViewModel에서 촬영 요청도 막힌다.
- [ ] **신규 양식에서 카메라 버튼을 같은 위치에 유지한다.** `dirty`에 의한 숨김과 `takeReceipt()` 거부만 제거한다. 저장·저장 확인·카메라 실행·인식·선택 대기 중 중복 촬영은 막는다. 기존 기록 편집에는 현재처럼 촬영 버튼을 제공하지 않는다. 카메라 취소 시 동작은 기존 capture ticket에 맡긴다.
- [ ] **실제 충돌이 있을 때 선택창을 띄운다.** 포맷 차이는 기존 숫자 파서를 사용해 비교한다. 주유일·주유량·리터당 단가·실제 결제액 중 직접 입력 또는 선택한 항목만 비교한다. 계산 연동을 직접 선택한 경우 OCR 결제액으로 모드가 바뀌면 충돌이다. 양식 값은 선택 전까지 그대로 두고, 화면에는 `영수증 값으로 바꿀까요?`, `입력값 유지`, `영수증 값 사용`을 표시한다. 뒤로 가기·바깥 터치는 `입력값 유지`와 동일하게 처리한다. 어느 선택이든 새 인식값으로 빈칸을 채운다. 저장은 별도 버튼으로만 한다.
- [ ] **결정 대기 상태를 복원한다.** 새 사진 URI와 후보 날짜·수량·단가·결제액을 기존 form Bundle에 저장한다. 복원 시 OCR을 중복 호출하거나 후보를 자동 반영하지 않는다. 후보가 없는 불완전한 복원은 기존 입력을 유지한 수기 모드로 돌아간다. 사진만 유실된 경우에도 자동 교체 없이 수기 복구 동작을 적용한다.
- [ ] **같은 기기 테스트를 재실행한다.** 버튼 위치, 촬영 취소, 값 보존과 교체, 0원, 계산 연동, 재생성, 선택 대기 중 저장 차단이 전부 통과해야 한다.
- [ ] **이 작업 파일만 커밋한다.** `git commit -m "Keep receipt capture available and confirm replacements"`.

### 작업 4. 기존 녹색 계열로 시스템 다크 모드 지원

**파일.** `OilNoteStyle.kt`, `OilNoteApp.kt`, `LedgerScreen.kt`, `EntryDetail.kt`, `EntryForm.kt`, `ReceiptReview.kt`, 신규 `frontend/app/src/main/res/values-night/themes.xml`, `AdaptiveLedgerScreenTest.kt`.

**인터페이스.** `internal fun oilNoteColorScheme(darkTheme: Boolean): ColorScheme`와 `@Composable internal fun OilNoteTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)`. 화면은 `MaterialTheme.colorScheme`를 소비한다.

- [ ] **먼저 실패하는 테스트를 작성한다.** `AdaptiveLedgerScreenTest.themeFollowsSystemDarkModeAndKeepsReadableRoles`에서 `DeviceConfigurationOverride.DarkMode(true)`와 `false`를 각각 적용해 `OilNoteTheme`에서 배경과 표면을 읽는다. 기존 라이트 배경은 `Color(0xfff3f5ef)`를 유지하고 다크 배경과 표면은 각각 `Color(0xff111c18)`, `Color(0xff172520)`가 되어야 한다. `onSurface/surface`, `onErrorContainer/errorContainer`, `onTertiaryContainer/tertiaryContainer`의 대비는 각 4.5:1 이상이어야 한다.
- [ ] **기기 테스트에서 실패를 확인한다.** `.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=kr.oilnote.app.ui.AdaptiveLedgerScreenTest"`. 기존 테마가 다크 설정에서도 밝은 표면을 선택하므로 실패해야 한다.
- [ ] **테마 역할을 적용한다.** 라이트 기본색은 녹색 `#125443`, 배경 `#F3F5EF`를 유지한다. 다크 기본색은 `#9ED5C1`/전경 `#0B382D`, 배경 `#111C18`, 표면 `#172520`/전경 `#E7F1EB`, 선택 컨테이너 `#184E3F`/전경 `#D0F0E2`, 수기·지정 결제액 컨테이너 `#412C1C`/전경 `#FBDDC0`를 사용한다. 회색·흰색 리터럴 배경을 `surface`, `background`, `surfaceVariant`로 바꾸고 기존 핵심 지출 카드에는 `inverseSurface`와 `inverseOnSurface`의 녹색 조합을 지정한다. 선택 상태와 오류는 계속 텍스트나 선택 semantics로 읽힌다.
- [ ] **플랫폼 날짜 선택기의 야간 리소스를 추가한다.** 기존 `Theme.OilNote`의 이름을 공유하는 `values-night/themes.xml`을 추가하고 야간 Material 부모 및 `#111C18` 창 배경을 지정한다. 같은 DatePicker와 시스템 바 동작을 유지한다.
- [ ] **기기 테스트와 화면 확인을 실행한다.** 같은 기기 테스트를 통과시킨 뒤 320dp와 740dp에서 시스템 라이트·다크를 바꿔 장부, 수기·검토 폼, 선택 행, 오류, 날짜 선택기, 시스템 바를 캡처한다. 사진의 실제 픽셀 색상은 라이트와 다크에서 동일하게 표시한다.
- [ ] **이 작업 파일만 커밋한다.** `git commit -m "Use system-aware light and dark themes"`.

### 작업 5. 장부 제목 정리와 큰 글씨 회귀 방지

**파일.** `LedgerScreen.kt`, `AdaptiveLedgerScreenTest.kt`.

**인터페이스.** 기존 `LedgerScreen(...)`과 `PeriodSummary(state: OilNoteUiState, enabled: Boolean, onAction: (UiAction) -> Unit)`를 사용한다. `ledger-list`, `ledger-period`, `add-entry` 태그와 `주/월/연`, `이전 기간/다음 기간` semantics를 유지한다.

- [ ] **먼저 실패하는 테스트를 작성한다.** `coverLedgerShowsOneListHeadingAndAllPeriodControlsAtMaxFont`에서 `TestViewport(320.dp, fontScale = 2f)`로 2026년 11월 30일~12월 6일을 표시한다. `주유 기록` 독립 제목은 0개, 목록 제목 `주유 내역`은 1개여야 한다. 세 기간 탭과 두 화살표가 이름을 가지고 눌리며, 48dp 이상인 추가 버튼과 마지막 행을 각각 스크롤해 표시할 수 있어야 한다. 기존 740dp 목록·상세 테스트도 유지한다.
- [ ] **작업 4의 기기 테스트 명령으로 실패를 확인한다.** 320dp에서 중복 제목의 부재를 확인하는 단언이 실패해야 한다.
- [ ] **요약 영역의 중복 `주유 기록` 제목을 제거한다.** 상단 `주유 메모`와 `주유 내역`은 유지한다. 탭은 기존 요약 상단 위치에서 끝 정렬하고, 긴 날짜는 화살표 옆에서 필요한 만큼 줄바꿈한다. 숫자와 단위, 기간 전환, 목록 스크롤, 추가 버튼 위치를 변경하지 않는다.
- [ ] **같은 기기 테스트를 재실행한다.** 320dp와 200%에서 문구와 버튼의 접근을 확인하고, 740dp에서는 목록과 상세에 서로 겹치는 영역이 없는지 확인한다.
- [ ] **이 작업 파일만 커밋한다.** `git commit -m "Simplify the ledger heading and verify large text"`.

### 작업 6. 통합 검증, 실기기 확인, 점수 갱신

**파일.** 구현 파일은 각 작업에 포함한다. 실기기 절차는 [Fold7 설치와 실물 테스트](../../../99_문서/Fold7_설치와_실물테스트_v1.2.md)를 사용한다. 구현이 끝난 뒤 기존 방문과 비교할 후속 리뷰를 `.unslop-anything/visits/`에 기록한다.

**인터페이스.** 디버그 APK와 AndroidJUnitRunner의 `kr.oilnote.app.ui` 테스트 패키지. 리뷰의 동일한 여섯 항목으로 비교한다.

- [ ] **빌드와 전체 UI 회귀를 실행한다.** `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.package=kr.oilnote.app.ui"`. 결과에 `BUILD SUCCESSFUL`과 UI 실패 0건을 확인하고 총 테스트 수를 기록한다. 실제 영수증 파일이 필요한 OCR 테스트는 실물 확인에서 별도로 실행한다.
- [ ] **에뮬레이터에서 주요 경로를 다시 걷는다.** 320dp·740dp에서 라이트·다크, 좁은 화면에서 200% 글씨를 확인한다. 첫 실행 → 수기 33.58 L × 1,489원/L → 계산 50,001원 → 실제 50,000원 저장 → 기간 합계 50,000원을 확인한다. 재촬영 → 이전 값 확인 → 저장, OCR 실패 → 사진을 보며 입력 → 저장도 확인한다.
- [ ] **Fold7에서 장부와 입력 흐름을 확인한다.** 접은 화면에서 입력 중 펼친 뒤 단가, 커서, 사진, 미확인 상태가 유지되는지 확인한다. 삼성 키보드로 다음 입력과 저장까지 이동하고, 시스템 뒤로 가기와 TalkBack으로 기간·주유량 단위·이전 사진 값 확인·저장 동작을 읽고 실행한다. 서로 다른 실물 영수증 두 장과 미인식·할인 사례를 사용해 주유일·주유량·단가·실제 결제액을 원본과 대조한다. 기기나 영수증 표본이 없으면 해당 결과를 미검증으로 기록한다.
- [ ] **권장값 지연의 가능성을 측정한다.** Fold7에서 같은 빌드와 조건으로 빈 장부와 합성 기록 5,000건의 수기 양식 열기를 각각 10회 프로파일링한다. 클릭부터 첫 입력 가능한 프레임까지의 중앙값·최댓값, 추천 집계가 메인 스레드를 사용하는 시간, 놓친 프레임을 기록한다. 추적에서 추천 집계가 메인 스레드의 프레임 지연 원인으로 확인되면 별도 변경에서 `suggest` 호출을 `Dispatchers.Default`로 옮기고, 같은 날짜 조건과 최신 초안에만 결과를 반영하는 테스트 및 동일 조건 재측정을 붙인다.
- [ ] **후속 리뷰를 기록한다.** 원래의 15/24와 항목별 점수를 같은 경로에서 비교한다. 확인 없는 이전 OCR 저장과 수기 전환 시 원본 소실이 해소됐는지 결과를 남긴다. 실기기·TalkBack·실물 OCR·성능 가운데 실행하지 못한 검증은 각각 미검증으로 표시한다.

### 작업 7. 화면기획과 개발설계 HTML v1.3 발행

**파일.** 신규 `99_문서/화면기획_v1.3.html`, 신규 `99_문서/개발설계_v1.3.html`.

**인터페이스.** 두 문서는 오프라인에서 파일로 열리며 상대 경로로 서로 연결한다. 기준본은 `99_문서/화면기획_v1.2.html`과 `99_문서/개발설계_v1.2.md`다.

- [ ] **화면기획 HTML을 작성한다.** 기존 화면 시연에 재촬영 확인, 미인식 사진을 보며 수기 입력, 수기 값과 OCR 값이 다를 때의 선택, 다크 모드와 큰 글씨에서의 장부를 반영한다. 예시 데이터와 브라우저에서의 OCR 시연 범위를 문서에 표시한다.
- [ ] **개발설계 HTML을 작성한다.** 값 출처·확인 상태, 덮어쓰기 선택과 복원, 임시 사진 수명, 테마 역할과 적응형 배치, 회귀 테스트와 실제 기기 검증 범위를 기록한다. 이 두 문서는 v1.3으로 이름을 붙이고 이전 버전은 이력으로 보관한다.
- [ ] **오프라인 검증을 한다.** 두 HTML을 로컬 브라우저에서 열고 상호 링크, 접은·펼친 화면, 재촬영·수기 전환 예시, 시스템 다크 동작을 확인한다. 개발설계의 상태와 동작 설명을 최종 앱 코드 및 실제 시험 결과와 대조한다.
- [ ] **새 문서 두 개와 계획만 커밋한다.** `git commit -m "Document the revised Oil Note design in v1.3"`.

## 실행 결과

- 작업 1–5의 수정은 `oil-note-review-fixes` 브랜치에 반영했다. 전부 미인식인 재촬영과 원본 파일이 먼저 사라진 경우에도 이전 OCR 값으로 저장되는 실패를 재현한 뒤 수정했다. 폐기 확인 중 인식이 끝날 때는 먼저 열린 폐기 확인을 우선한다.
- JVM 단위 테스트 42개와 Android 15 에뮬레이터 UI 테스트 37개가 통과했다. 실물 영수증과 실제 Fold7에서는 시험하지 않았다. TalkBack과 하드웨어 성능도 검증하지 않았다.
- 화면기획 HTML의 경우 로컬 브라우저에서 기존 OCR 예시를 본 뒤 새 로컬 사진을 고르는 경로에도 같은 확인 조건을 적용했다. 두 HTML의 상호 링크와 375px 배치, 접은·펼친 미리보기, 큰 글씨, 다크 테마를 확인했다.
- [화면기획 v1.3](../../../99_문서/화면기획_v1.3.html) · [개발설계 v1.3](../../../99_문서/개발설계_v1.3.html)
