# KAIRO Player PC — DESIGN.md

Normativa visual para `desktop-qt/` (Qt Quick 6.8.3 / Direct3D 11).

## 1. Cero botones de solo texto
- Navegación lateral, acciones globales de cabecera, controles de transporte, pestañas principales, interruptores DSP y CTAs primarios deben declarar un `KairoIcon` semántico válido del diccionario `KairoIconGlyphs.js`.
- Los botones solo-ícono (en barra de título, cápsula de transporte o barras de herramientas) deben incluir `ToolTip` y atajo de teclado cuando aplique.
- Los botones de solo texto quedan restringidos a enlaces terciarios o confirmaciones destructivas secundarias.

## 2. Cuatro arquitecturas de estilo cerradas
Toda la UI consume un único contrato semántico desde `KairoTheme` (alimentado por `kairo.tonalPalette` en C++20):
- `kairo_expressive` (default): contención tonal cálida/tintada de 5 niveles, barra lateral flotante desacoplada, transporte conectado asimétrico, `Material Symbols Rounded` con eje `FILL` animado y `expressive_motion`.
- `kairo_glass`: cristal esmerilado/líquido con niveles explícitos (`flat`, `frosted`, `liquid`), scrim adaptativo por luminancia de portada y bisel especular sutil.
- `kairo_studio`: evolución limpia de Neo-Hardware Editorial (superficies mate anodizadas, bordes hairline de `1 px`, tipografía monoespaciada tabular para telemetría DSD/PCM).
- `kairo_amoled`: lienzo base `#000000` puro con contenedores elevados mínimos y alto contraste.

Ninguna vista debe usar colores hexadecimales literales para superficies, bordes o texto neutro. Los 34 presets existentes se mapean como semillas/layouts que heredan siempre una de estas 4 arquitecturas.

**Regla QML crítica:** Nunca nombrar propiedades `onXxx` (p. ej. `onPrimary` u `onAccent`), porque QML los reserva para manejadores de señal. Usar siempre `snake_case` explícito (`text_on_accent`, `text_on_primary`, `text_on_secondary_container`).

## 3. Contención tonal sobre bordes de 1 px
- En `kairo_expressive`, `kairo_glass` y `kairo_amoled`, las tarjetas, filas de lista y contenedores principales se separan mediante la escalera tonal (`bg` → `surface_container_low` → `surface_container` → `surface_container_high` → `secondary_container`), sin bordes duros de `1 px` (salvo el bisel especular de cristal o estados de foco/borde semántico explícito).
- Los trazos hairline `1 px` se reservan para `kairo_studio` (precisión de instrumento).

## 4. Guardarraíles técnicos y ADN KAIRO
- **Cero FBO por ícono:** prohibido `layer.enabled: true` en `KairoIcon.qml`. Los glifos se renderizan con la fuente variable recortada `kairo_symbols_rounded.ttf` vía DirectWrite (`font.variableAxes`). Mantener siempre el backend de texto por defecto en Windows (no GDI).
- **Cero compilación HLSL en runtime:** prohibido `QtQuick.Effects` / `MultiEffect` (evita depender de `d3dcompiler_47.dll`). El cristal usa `ShaderEffectSource` mipmap (`1/8` frosted, `1/10` liquid) hasta que `fxc.exe` (Windows SDK) esté disponible para precompilar shaders DXBC Dual Kawase / SDF con `qsb -c`.
- **Rendimiento:** sostener `≥ 160 FPS` en monitor de 165 Hz (`--bench-waveform`), `0` warnings en `qt_diag.log` y `FrameAnimation` pausado cuando no hay reproducción o la ventana está minimizada.
- **Accesibilidad:** contraste WCAG 2.2 AA `≥ 4.5:1` en texto, `≥ 3:1` en controles interactivos y glifos redundantes junto al color en estados de audio (`◆ DSD`, `▲ HR`, `● BP`, `● LIVE`).
- **Identidad propia:** conservar siempre visibles y protagonistas el Signal Path LED interactivo, las Bandas Obi japonesas Showa, el Dial Analógico de Radio, los modos Vinilo/Casete y el Ecualizador Paramétrico de 64 bits.

## 5. Sistema de Diseño Android (Jetpack Compose)
Fuente única de verdad en `android/app/src/main/java/com/hifi/dacplayer/ui/theme/KairoTokens.kt` + `HiFiTheme.kt`:
- **`KairoMotionTokens`:** resortes físicos nombrados (`Snappy` `dampingRatio = 1.0`, `Expressive` `dampingRatio = 0.88`, `FadeIn` `180 ms`, `FadeOut` `150 ms` solo para opacidad), respetando `animationsMode == "reduced"`.
- **`KairoGlassTokens`:** 3 niveles cerrados (`Flat`, `Frosted`, `Liquid`) con borde especular fino (`0.5–1 dp`) y degradación automática a `Flat` en Android < 12 o cuando `PowerManager.isPowerSaveMode` está activo.
- **`KairoHapticTokens`:** helpers centralizados (`tick`, `longPress`, `confirm`).
- **`KairoIcons`:** catálogo semántico único (`Icons.Rounded.*` + `AutoMirrored.Rounded.*`) con `contentDescription` obligatorio vía `KairoIconView`.
- **Personalización contextual (`CustomizableSection`):** pulsación larga de `380 ms` con escala `0.96f` + overlay flotante con mini-vistas previas visuales + *Restablecer sección*. Se persiste dentro del mismo `KairoDesignConfig` (`mini_player_section_json`, incluyendo chips técnicos modulares `FLAC / DSD`, `24-bit`, `kHz`, `DAC`).
- **Prohibiciones (protegidas por `DesignSystemGuardTest.kt`):**
  - Prohibidos colores `Color(0x...)` literales o radios sueltos fuera del tema en archivos nuevos/migrados.
  - Prohibidos `tween(...)` para transiciones físicas fuera de `KairoMotionTokens`.
  - Prohibidos contadores de tiempo sin `fontFeatureSettings = "tnum"`.
  - Prohibidas cargas de carátulas sin redimensionar al tamaño real del contenedor.
  - Prohibidos botones de ícono sin `contentDescription`.
  - Prohibido tocar o bloquear el hilo de audio en NDK C/C++ desde la UI.
