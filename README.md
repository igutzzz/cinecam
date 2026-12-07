# CineCam

Câmera de cinema manual para Android, feita para o **Samsung Galaxy A55** (SM-A556E). Grava com controles manuais e um perfil **Log** plano, e exporta uma **LUT `.cube`** para converter as imagens para Rec.709 no DaVinci Resolve.

> App original e independente. Não é afiliado à Blackmagic Design nem à Samsung.

## Recursos

- **Formato:** 4K (3840×2160) ou 1080p, a 24/25/30 fps, em HEVC ou H.264, de 20 a 150 Mb/s.
- **Áudio:** AAC estéreo, 48 kHz, 192 kb/s, com medidor de nível (vermelho acima de −3 dB).
- **Perfis:**
  - **VÍDEO:** a imagem normal do celular.
  - **LOG:** uma curva plana, para colorir depois.
- **Exposição:**
  - **Automática:** compensação de −2 a +2 EV e trava.
  - **Obturador manual:** em ângulo (45° a 360°). O ISO fica fixo pelo celular.
- **Balanço de branco:**
  - **AWB:** automático, com trava.
  - **Presets:** Incandescente, Fluorescente, Luz do dia e Nublado.
  - **Kelvin manual:** de 2300 a 10000 K, com tint.
- **Foco:** contínuo, toque na imagem para focar, ou manual por distância. Só na lente principal.
- **Lentes:** principal (1x), grande-angular (.5x) e frontal, com zoom.
- **Auxílios de monitoração:** zebra (50–100%), peaking, LUT de monitor (mostra o LOG já convertido), grade de terços, guias de enquadramento (2.39, 1.85, 9:16, 4:5), nível do horizonte e histograma.
- **Segurança da gravação:**
  - A tela não apaga durante o uso.
  - O tempo livre aparece embaixo do cronômetro.
  - O REC é recusado com menos de 30 s de espaço.
  - Se o armazenamento acabar, o clipe é finalizado e salvo.
  - Lente e formato ficam travados durante a gravação.
- **Configurações:** todas são lembradas entre um uso e outro.

### Lentes do Galaxy A55 (medido no aparelho)

| Lente | Obturador manual | Foco manual | Kelvin | LOG | 4K | 25 fps |
|---|---|---|---|---|---|---|
| Principal (1x) | sim | sim | sim | sim | sim | sim |
| Grande-angular (.5x) | sim | não (foco fixo) | sim | sim | sim | não |
| Frontal | não | não (foco fixo) | sim | sim | não | não |

Os controles que uma lente não suporta ficam ocultos quando ela está selecionada.

**Limitação conhecida:** o A55 não aceita ISO manual pela API de câmera do Android (Camera2 LIMITED). Com o obturador manual, o ISO fica a cargo do celular. ISO manual está planejado para a próxima versão.

## Como usar

### Instalação

1. Baixe ou compile o `app-debug.apk` (veja [Compilar](#compilar)).
2. Instale no celular: `adb install -r app-debug.apk`, ou abra o APK no próprio celular.
3. Na primeira abertura, permita **câmera** e **microfone**. Se negar, o app mostra uma explicação e o botão **Permitir**. Se a permissão foi bloqueada, esse botão abre as configurações do app.

O app funciona só na horizontal.

### A tela

**Barra superior** (da esquerda para a direita):

| Botão | O que faz |
|---|---|
| `4K 30` / `HEVC 80 Mb/s` | Abre o painel de formato: resolução, fps, codec e bitrate. |
| `LOG` / `VÍDEO` | Alterna o perfil. |
| `AUTO 1/30 +0,0` ou `180° 1/60` | Abre o painel de exposição: Auto com compensação e **Travar**, ou um ângulo de obturador. |
| `AWB 5200K` ou `5600K` | Abre o painel de balanço de branco: AWB com **Travar**, presets, e sliders de Kelvin e Tint. |
| `Ajustes` | Abre os auxílios: zebra (− / +), Peaking, LUT de monitor, Grade, Nível e guias. |

Toque de novo no mesmo botão para fechar o painel.

**Barra inferior:**
- **Histograma:** a última coluna fica vermelha quando há pixels estourados.
- **Foco:** `AF` volta ao foco contínuo, e o slider ajusta o foco manual (∞ à esquerda). Na lente principal, toque na imagem para focar naquele ponto.
- **Lentes e zoom:** `1x` / `.5x` / `Frontal` escolhem a lente, e o slider ajusta o zoom.
- **Botão REC:** abaixo dele ficam o cronômetro e o espaço livre (`Livre N min`, em vermelho abaixo de 2 min).
- **Medidor de áudio:** em dBFS.

Avisos de erro aparecem numa faixa vermelha no topo. Toque nela para fechar.

### Kelvin e calibração

A primeira vez que você usa Kelvin numa lente, o app calibra o balanço de branco: mostra **"Calibrando balanço de branco…"** por cerca de 6 s. A calibração fica salva, então isso só acontece uma vez por lente.

### Dicas de exposição em LOG

- O LOG é plano e mais escuro de propósito. Ligue **LUT de monitor** para ver a imagem já convertida enquanto grava. O arquivo continua em LOG.
- Use a **zebra** em 95% para não estourar as altas luzes.
- **Exposição automática:** o celular expõe o LOG cerca de 1/3 de stop mais escuro que o VÍDEO. Para resultados consistentes, use o **obturador manual** (180° é o padrão de cinema) ou trave a exposição.

### Onde ficam os arquivos

| O quê | Onde |
|---|---|
| Vídeos | `Movies/CineCam/CINE_AAAAMMDD_HHMMSS.mp4` (aparecem na galeria) |
| LUT | `Documents/CineCam/CineCam_Log_to_Rec709.cube` |

A LUT é regravada sempre que o app abre, então está sempre de acordo com a versão instalada.

### Colorindo no DaVinci Resolve

1. Copie para o computador os clipes LOG e o arquivo `CineCam_Log_to_Rec709.cube`.
2. No Resolve, abra **Project Settings → Color Management → Lookup Tables → Open LUT Folder** e coloque a `.cube` nessa pasta. Depois clique em **Update Lists**.
3. Na página **Color**, clique com o botão direito no nó do clipe e escolha **LUTs → CineCam_Log_to_Rec709**.
4. Faça seus ajustes de cor num nó **antes** do nó da LUT. Assim você trabalha com toda a latitude do LOG.

A LUT converte para Rec.709 (curva BT.709) e deixa a imagem com o mesmo brilho do perfil VÍDEO do celular.

## Código

Kotlin, Jetpack Compose, Camera2, OpenGL ES 3.0 e MediaRecorder. Sem dependências além do AndroidX e do Compose.

```
app/src/main/java/app/cinecam/
├── MainActivity.kt          ciclo de vida: abre/fecha câmera, finaliza o clipe ao pausar, tela sempre ligada
├── camera/
│   ├── CameraController.kt  sessão Camera2 (preview + gravador), reabertura, calibração de WB, erros
│   ├── CameraSettings.kt    o estado de todos os controles (exposição, foco, WB, formato, perfil)
│   ├── LensCaps.kt          o que cada lente do A55 suporta (medido no aparelho)
│   └── RequestBuilder.kt    CameraSettings → CaptureRequest (curva de tom, ganhos de WB, obturador…)
├── color/
│   ├── LogCurve.kt          a curva Log: y = 0,09 + b·log10(c·x + 1), cinza médio → 0,40
│   ├── CubeLut.kt           gera a LUT 3D Log → Rec.709 (.cube, 33³)
│   └── WhiteBalance.kt      Kelvin ↔ ganhos de cor, a partir da calibração por lente
├── exposure/Shutter.kt      ângulo ↔ tempo de exposição; limita a 1/fps e à faixa da lente
├── preview/
│   ├── PreviewRenderer.kt   GLSurfaceView: zebra, peaking, LUT de monitor, histograma
│   └── Histogram.kt         64 faixas de luminância
├── record/
│   ├── Recorder.kt          MediaRecorder com superfície persistente; nomes únicos; guarda de espaço
│   ├── AudioMeter.kt        nível de pico em dBFS
│   └── LutExport.kt         grava a .cube em Documents/CineCam
├── sensors/HorizonLevel.kt  inclinação pelo sensor de rotação
├── settings/                SharedPreferences "cinecam" via um codec puro (testável)
└── ui/                      telas Compose: barras, painéis, sobreposições, permissões, regras puras (ScreenLogic)
app/src/main/assets/         shaders do preview (preview.vert, preview.frag)
spike/camera-probe/          app de sondagem usado para medir as lentes e os clipes no aparelho
docs/superpowers/            especificação (com resultados medidos) e plano de implementação
```

### Decisões importantes

- **A curva Log** é aplicada pela curva de tom do próprio Camera2 (`TONEMAP_MODE_CONTRAST_CURVE`). Ela tem um ganho medido de 1,63, porque o perfil normal do A55 é cerca de 0,7 EV mais claro que um Rec.709 puro.
- **Os clipes são gravados direto pelo caminho do arquivo** e indexados pelo MediaScanner. No A55, gravar por um descritor do MediaStore falha ao finalizar o arquivo (EIO).
- **O gravador usa uma superfície persistente**, então a sessão de câmera sobrevive entre clipes e o REC começa sem atraso.
- **O Kelvin é feito com ganhos de cor calibrados por lente.** A calibração parte dos presets de AWB do próprio aparelho, porque o A55 não informa a temperatura de cor.

### Compilar

Requisitos: JDK 17 ou mais novo, Android SDK 36 e Gradle 8.14. O projeto não traz o Gradle wrapper.

```bash
gradle assembleDebug          # APK em app/build/outputs/apk/debug/app-debug.apk
gradle testDebugUnitTest      # testes unitários (JVM)
```

O `gradle.properties` traz dois ajustes da máquina de desenvolvimento original. Remova ou adapte os dois em outra máquina:
- `systemProp.javax.net.ssl.trustStoreType=Windows-ROOT`: usa os certificados do Windows.
- `android.aapt2FromMavenOverride=…`: aponta para o `aapt2` do SDK local.

Crie também o `local.properties` com `sdk.dir=<caminho do Android SDK>`.

O `localrepo/` traz alguns jars que o repositório Maven bloqueava na rede original.

### Testes

Os testes unitários cobrem a parte que não depende do aparelho:
- a curva Log e a LUT, incluindo a volta do cinza médio
- Kelvin ↔ ganhos
- os limites do obturador
- o histograma
- o nível do horizonte
- a codificação das configurações
- os nomes de arquivo
- as regras da tela: o que cada lente aceita, menus de bitrate, quando reabrir a câmera e tempo livre

O comportamento no aparelho foi verificado no Galaxy A55. Os resultados estão no fim de [`docs/superpowers/specs/2026-12-07-cinecam-design.md`](docs/superpowers/specs/2026-12-07-cinecam-design.md).

## Próximos passos

- ISO manual, investigando o que o modo Pro da câmera da Samsung usa.
- Clipes acima de 4 GB: testar tomadas longas a 150 Mb/s e dividir automaticamente se houver limite.
- Não deixar a calibração de WB acontecer durante uma gravação.
