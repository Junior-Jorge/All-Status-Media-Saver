# All Status Saver

Aplicativo Android leve para baixar vídeos e guardar mídias das principais redes
sociais, feito em Kotlin + Jetpack Compose. O APK de release ocupa cerca de 1,3 MB.

## Funcionalidades

- **💬 WhatsApp** — mostra os status (fotos e vídeos) vistos no telefone numa grelha
  com pré-visualização; guarda ou partilha cada um com um toque.
- **🎵 TikTok** — baixa vídeos **sem marca de água**.
- **📘 Facebook** — baixa vídeos e Reels públicos.

Todos os ficheiros são guardados em `Downloads/BaixaVideos` no telefone.

## Requisitos

- Android 8.0 (API 26) ou superior.
- Na primeira utilização, escolher a pasta `.Statuses` do WhatsApp no seletor do
  sistema. A autorização fica guardada; não é preciso repetir.

O app **não** pede acesso a todos os ficheiros do telefone. A leitura dos status
usa o Storage Access Framework, limitado à pasta que escolheste.

## Como compilar

```bash
# Precisa do Android SDK. Defina JAVA_HOME para um JDK 17+.
./gradlew assembleDebug        # APK de debug
./gradlew testDebugUnitTest    # testes unitários
./gradlew assembleRelease      # APK de release, com R8 e shrinking
```

O APK de debug fica em `app/build/outputs/apk/debug/app-debug.apk`.

Para assinar o release, copia `keystore.properties.example` para
`keystore.properties` e preenche com os teus dados — esse ficheiro está no
`.gitignore` e nunca deve ser versionado.

## Estrutura

| Ficheiro | Papel |
|---|---|
| `MainActivity.kt` | Interface: abas, grelha de status, downloads |
| `AppViewModels.kt` | Estado e trabalho em segundo plano; cache de miniaturas |
| `VideoFetcher.kt` | Extração dos links de TikTok / Facebook |
| `StatusFinder.kt` | Localiza os status via Storage Access Framework |
| `Saver.kt` | Guarda ficheiros em Downloads via MediaStore |

Os downloads correm no `viewModelScope`, por isso continuam quando mudas de aba
ou rodas o ecrã. Só um download completo é publicado em Downloads: se a ligação
cair a meio, o ficheiro parcial é apagado.

## Testes

```bash
./gradlew testDebugUnitTest
```

Cobrem a sanitização de nomes de ficheiro e a extração de links (Facebook e
TikTok), que são as partes que mais provavelmente partem quando as plataformas
mudam o HTML ou a API.

## Serviços de terceiros

O TikTok é resolvido através de `tikwm.com`, um serviço externo gratuito. Se esse
serviço mudar ou fechar, a aba do TikTok deixa de funcionar. O link que colas é
enviado para lá — está descrito na [política de privacidade](docs/index.html).

## Aviso

Este app é para uso pessoal. Baixar conteúdo de terceiros pode violar os termos
de serviço das plataformas e/ou direitos de autor. Use apenas com conteúdo
próprio ou com a devida autorização.

## Licença

[MIT](LICENSE).
