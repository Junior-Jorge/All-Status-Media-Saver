# All Status media- Saver

Aplicativo Android leve (~9 MB) para baixar vídeos e guardar mídias das principais redes sociais, feito em Kotlin + Jetpack Compose.

## Funcionalidades

- **💬 WhatsApp** — mostra os status (fotos e vídeos) vistos no telefone numa grelha com pré-visualização e guarda-os com um toque.
- **▶️ YouTube** — baixa vídeos e Shorts (com opção de baixar só o áudio em M4A), via NewPipeExtractor.
- **🎵 TikTok** — baixa vídeos **sem marca de água**.
- **📘 Facebook** — baixa vídeos e Reels públicos.

Todos os ficheiros são guardados em `Downloads/BaixaVideos` no telefone.

## Requisitos

- Android 8.0 (API 26) ou superior.
- Permissão de acesso aos ficheiros (para ler os status do WhatsApp).

## Como compilar

```bash
# Precisa do Android SDK. Defina JAVA_HOME para um JDK 17+.
./gradlew assembleDebug
```

O APK fica em `app/build/outputs/apk/debug/app-debug.apk`.

## Estrutura

| Ficheiro | Papel |
|---|---|
| `MainActivity.kt` | Interface (abas, grelha de status, downloads) |
| `VideoFetcher.kt` | Extração dos links de YouTube / TikTok / Facebook |
| `StatusFinder.kt` | Localiza os status do WhatsApp no armazenamento |
| `Saver.kt` | Guarda ficheiros em Downloads via MediaStore |

## Aviso

Este app é para uso pessoal. Baixar conteúdo de terceiros pode violar os termos de serviço das plataformas e/ou direitos de autor. Use apenas com conteúdo próprio ou com a devida autorização.
