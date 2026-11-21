# Reperibile

App Android pessoal para ficar "de plantão": só os contatos com estrela (e os avisos
do ntfy) furam o silêncio, e quem não está na agenda é rejeitado sem deixar rastro. O
`README.md` explica o funcionamento.

## Convenções

- Nomes de classes, métodos, propriedades e variáveis em **inglês**.
- Comentários do código em **italiano**.
- Interface em **italiano** primeiro: `res/values/strings.xml` é italiano. Outras línguas,
  se vierem, entram como `values-xx`.
- Nenhum travessão (— ou –) em texto, comentário ou string: use parênteses, vírgulas ou
  dois-pontos.
- Ajuda dos scripts PowerShell em italiano, baseada em comentário; o `#Requires -Version 7.4`
  vai depois do `param`.

## Plataforma

- `minSdk 36`: o telefone de referência tem Android 17. Não há código para versões antigas.
- Nenhuma dependência além do Kotlin e do framework Android: sem AndroidX, sem Google Play
  Services. Não acrescente bibliotecas sem necessidade clara.
- A interface é montada em código (`MainActivity`), sem layouts XML.
- O app não pode usar acessibilidade, sobreposição de tela nem captura de tela: o Play
  Integrity dos bancos sinaliza apps com essas capacidades.

## Build

Na máquina de desenvolvimento (Linux) há JDK 17 (pelo mise) e Android SDK em `~/Android/Sdk`, com
`ANDROID_HOME` definido: `./gradlew assembleDebug` compila localmente, e o ADB está no PATH.
A referência continua sendo o GitHub Actions (`.github/workflows/build.yml`), que gera o APK
de release assinado. Depois de um push, confira o resultado da execução antes de dar o
trabalho por terminado.

A release é assinada com a chave definitiva, que vem dos segredos do GitHub
(`REPERIBILE_KEYSTORE_BASE64`, `REPERIBILE_KEYSTORE_PASSWORD`) e só nas builds de `main`.
Nunca ponha chave nem senha de assinatura no repositório. A impressão digital do certificado
fica em `tools/release-certificate.sha256`: a CI e o script de instalação conferem o APK
contra ela.
