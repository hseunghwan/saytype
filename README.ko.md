<div align="center">

<img src="docs/assets/icon.svg" width="88" alt="">

# SayType

**말은 편하게, 글은 깔끔하게.**

Android, Windows, Ubuntu에서 쓰는 오픈소스 음성 입력 앱입니다. 말은 내 PC가 알아듣습니다.

[![Android build](https://github.com/hseunghwan/saytype/actions/workflows/android.yml/badge.svg)](https://github.com/hseunghwan/saytype/actions/workflows/android.yml)
[![Desktop build](https://github.com/hseunghwan/saytype/actions/workflows/desktop.yml/badge.svg)](https://github.com/hseunghwan/saytype/actions/workflows/desktop.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-1e1e1e)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3554c8)
![Windows 10+](https://img.shields.io/badge/Windows-10%2B-3554c8)
![Ubuntu 24.04+](https://img.shields.io/badge/Ubuntu-24.04%2B-3554c8)

[시작하기](#시작하기) · [구조](#구조) · [개인정보](#내-말은-어디로-가나요) · [English](README.md)

<br>

<img src="docs/assets/demo.gif" width="760" alt="군말과 정정이 섞인 말을 하면 SayType이 깔끔한 문장 하나로 문자 메시지에 입력합니다.">

</div>

## 왜 만들었나요

말은 엄지로 치는 것보다 빠릅니다. 나온 글을 고치기 전까지는요. 보통 받아쓰기는 "음"도, 중간에 바꾼 말도 전부 적습니다. SayType은 결국 하려던 말만 적습니다.

이런 일을 잘하는 음성 앱은 대개 남의 서버에서 돌아갑니다. SayType은 이미 갖고 있는 내 PC의 GPU로 음성을 인식합니다.

## 무엇을 하나요

| | 이렇게 말하면 | 이렇게 입력돼요 |
| --- | --- | --- |
| **받⁠아⁠쓰⁠기** | "Um, so let's move the, the design review to Thursday. No, Friday at three. And, uh, ask Mina to bring the final mockups." | Let's move the design review to Friday at three, and ask Mina to bring the final mock-ups. |
| **번⁠역** | "sorry I'm running ten minutes late start without me" | 죄송합니다, 10분 정도 늦을 것 같아요. 저 없이 시작하세요. |
| **말⁠로 고⁠치⁠기** | 칸에 `hey can u send me the file asap thx`가 있을 때 "make it polite" | Hello, could you please send me the file when you have a moment? Thank you very much! |
| **대⁠신 써 주⁠기** | "a short note to my landlord that the kitchen tap is leaking" | Hi, I wanted to let you know that the kitchen tap is leaking. Could you please take a look when you have a chance? Thank you. |

기본 모델이 실제로 내놓은 결과입니다. 한국어로 말해도 똑같이 동작합니다.

<div align="center">
<img src="docs/assets/screens.png" width="860" alt="번역할 언어 고르기, 다른 키보드 위에 뜬 버블, 기록, 홈 통계 화면">
</div>

- **어느 앱에서나 됩니다.** 휴대폰에서는 키보드로 써도 되고, 쓰던 키보드를 그대로 두고 떠 있는 버블을 눌러도 됩니다. 컴퓨터에서는 단축키를 누르고 말하면 됩니다.
- **내 단어를 배웁니다.** 이름을 한 번 고치면 사전에 넣어 둡니다.
- **말한 것을 잃지 않습니다.** 녹음은 모두 기록에 남습니다. 서버가 꺼져 있었다면 나중에 다시 시도하면 됩니다.
- **엉뚱한 곳에 넣지 않습니다.** 처리하는 동안 다른 칸으로 옮기면 거기에 멋대로 넣지 않습니다.
- **민감한 칸은 건드리지 않습니다.** 비밀번호 칸에서는 음성 입력이 꺼집니다.
- **화면은 한국어와 영어로 나옵니다.** 인식은 Whisper가 아는 언어를 모두 지원합니다.

## 내 말은 어디로 가나요

```mermaid
flowchart LR
    A["휴대폰, 컴퓨터<br/>녹음"] -- "음성, Tailscale로" --> B["내 PC<br/>GPU에서 Whisper"]
    B -- "텍스트만" --> C["Anthropic<br/>Claude가 다듬기"]
    C -- "다듬은 글" --> B
    B --> D["휴대폰, 컴퓨터<br/>입력"]
```

- **음성**은 내 PC까지만 갑니다.
- **텍스트**는 PC에 로그인된 Claude CLI를 거쳐 Anthropic으로 갑니다. 말로 고칠 때는 고칠 글도 함께 갑니다.
- **AI 다듬기를 끄면** 일반 받아쓰기는 내 기기 밖으로 나가지 않습니다. 대신 들은 그대로 입력됩니다.
- **기록과 녹음**은 녹음한 기기에만 저장되고, 보관 기간은 직접 정합니다.
- **계정도, 사용 분석도, SayType 서버도 없습니다.**

말한 내용이 명령으로 실행되는 일은 없습니다. 게이트웨이는 도구를 모두 뺀 상태로 Claude를 실행하고, 도구가 하나라도 보이면 바로 종료합니다. 자세한 내용과 이를 뚫어 보는 테스트는 [보안 모델](server/README.md#security-model)(영어)에 있습니다.

## 시작하기

### Windows PC에서

[최신 릴리스](https://github.com/hseunghwan/saytype/releases/latest)에서 SayType을 설치하고, 처음 설정할 때 **이 PC에서 실행**을 고르세요. 앱이 게이트웨이를 설치하고 계속 켜 둡니다. 처음에는 음성 모델(약 1.6GB)을 내려받습니다.

준비물은 다음과 같습니다.

- NVIDIA GPU가 있는 Windows PC, Python 3.11, 로그인된 [Claude CLI](https://code.claude.com/docs)
- 다른 기기에서도 쓰려면 양쪽에 [Tailscale](https://tailscale.com). 밖에서도 PC에 접속할 수 있습니다.

### 휴대폰에서

휴대폰에 넣을 주소와 토큰은 데스크톱 앱의 **서버** 화면에 나옵니다.

1. Android 8.0 이상 휴대폰에서 [최신 릴리스](https://github.com/hseunghwan/saytype/releases/latest)의 APK를 내려받아 여세요. 처음에는 브라우저에서 앱을 설치하도록 허용할지 Android가 물어봅니다.
2. SayType을 열고 안내를 따라가세요. 주소와 토큰을 입력하고, 키보드를 켜고, 연습까지 해 볼 수 있습니다.

휴대폰이 연결되지 않으면 [문제 해결](server/README.md#troubleshooting)(영어)을 보세요.

### Ubuntu나 다른 PC에서

같은 릴리스의 `.deb`나 Windows 설치 파일을 설치하고 주소와 토큰을 입력하세요. Wayland를 쓰는 GNOME이 한 번 물어보는 권한은 [desktop/README.md](desktop/README.md)(영어)에 설명해 두었습니다.

### 데스크톱 앱 없이

```powershell
git clone https://github.com/hseunghwan/saytype
cd saytype
powershell -ExecutionPolicy Bypass -File server\run.ps1
```

창에 `http://100.`으로 시작하는 주소와 토큰이 나옵니다. 앱을 직접 빌드하려면 [android/README.md](android/README.md#build-and-test)와 [desktop/README.md](desktop/README.md#build-and-test)(영어)를 보세요.

## 얼마나 빠른가요

3.5초짜리 한국어 문장을 말하고 끝내기를 누르면 약 **1.7초** 뒤에 글이 들어갑니다.

| 단계 | 시간 |
| --- | --- |
| 음성 인식 (Whisper large-v3-turbo) | 약 0.55초 |
| 다듬기 (Claude Haiku) | 약 0.9초 |
| 휴대폰에서 하는 일 | 0.1~0.2초 |

RTX 4070 SUPER PC와 같은 PC의 에뮬레이터에서 5번 잰 중앙값입니다(1.63~2.02초). 모바일 데이터를 쓰면 그만큼 더 걸립니다.

## 구조

| 폴더 | 내용 |
| --- | --- |
| [`android/`](android/README.md) | Kotlin과 Jetpack Compose로 만든 앱입니다. 키보드와 버블은 하나의 세션을 보여 주는 얇은 화면이고, 동작은 순수 함수로 된 상태 기계가 정합니다. |
| [`desktop/`](desktop/README.md) | Rust와 Tauri, React로 만든 앱입니다. 상태 기계와 프롬프트는 Android와 같고, 다른 앱의 입력칸을 읽고 채우는 코드가 더 있습니다. |
| [`server/`](server/README.md) | OpenAI 방식 API를 제공하는 작은 Python 게이트웨이입니다. GPU에서 faster-whisper를, 도구를 모두 막은 Claude CLI를 실행합니다. |

앱은 OpenAI 형식으로 통신합니다. `/audio/transcriptions`와 `/chat/completions`를 제공하는 다른 서버에도 연결할 수 있습니다.

## 알아 두세요

- 아직 초기 단계입니다. Galaxy S23+(Android 17)와 Android 16 에뮬레이터에서 써 봤고, 다른 휴대폰은 확인하지 못했습니다.
- 데스크톱 앱은 이제 막 나왔습니다. Linux는 Ubuntu 24.04와 26.04의 GNOME에서, 가상 화면과 녹음된 음성으로 시험했습니다.
- 게이트웨이는 NVIDIA GPU가 있는 Windows에서 돌아갑니다. Linux와 macOS는 확인하지 못했습니다.
- 다듬기는 본인의 Claude 사용량을 씁니다.
- 휴대폰에서는 음성 전용 키보드라 글자 키가 없습니다. 지구본 키를 누르면 쓰던 키보드로 돌아갑니다.
- 모델이 실수할 때가 있습니다. 특히 **대신 써 주기**는 말하지 않은 내용을 덧붙이기도 하니 보내기 전에 읽어 보세요.

## 참여하기

지금은 다른 휴대폰에서 써 본 버그 제보가 가장 도움이 됩니다. 개발 환경과 규칙은 [CONTRIBUTING.md](CONTRIBUTING.md)(영어)에, 보안 문제를 알리는 방법은 [SECURITY.md](SECURITY.md)(영어)에 있습니다.

## 감사의 말

SayType은 [faster-whisper](https://github.com/SYSTRAN/faster-whisper), [Whisper](https://github.com/openai/whisper), [Claude](https://claude.com) 위에서 동작합니다. 사전과 언어 관련 문구 일부는 [OpenTypeless](https://github.com/tover0314-w/opentypeless)에서 [MIT 라이선스](android/licenses/opentypeless-desktop-MIT.txt)로 가져왔습니다.

[MIT](LICENSE)
