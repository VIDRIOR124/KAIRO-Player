# KAIRO Player para Xbox (Developer Mode)

Guía rápida para instalar y usar **KAIRO Player** en Xbox One / Xbox Series X|S en **Modo Desarrollador (Dev Mode)**.

---

## 1. Requisitos previos
1. Tener activado **Xbox Dev Mode** en tu consola (app *Xbox Dev Mode Activation* desde la Microsoft Store).
2. Abrir **Dev Home** en el Xbox y verificar que el **Xbox Device Portal** esté encendido (verás una dirección como `https://192.168.X.X:11443`).
3. Tu PC y tu Xbox deben estar en la misma red Wi-Fi o Ethernet.

---

## 2. Instalación vía Xbox Device Portal
1. Abre en el navegador de tu PC la URL del **Xbox Device Portal** (ej. `https://192.168.1.50:11443`). Si el navegador advierte sobre el certificado HTTPS, continúa (*Avanzado → Continuar*).
2. En el menú **Home → My games & apps**, haz clic en **Add**.
3. Selecciona el archivo principal **`.msix`** (ej. `KAIROPlayer.Xbox_1.0.0.0_x64.msix`) y haz clic en **Next**.
4. En la pantalla de dependencias (**Dependencies**), agrega todos los archivos `.appx` que están dentro de la carpeta `Dependencies\x64\` (por ejemplo `Microsoft.NET.Native.Framework`, `Microsoft.NET.Native.Runtime`, `Microsoft.VCLibs.x64...`).
5. Si el portal pide certificado, selecciona `KAIROPlayer.Xbox_DevCert.cer` (o marca la opción de confiar/instalar el paquete de prueba) y haz clic en **Start**.
6. Una vez instalado, en el Xbox verás **KAIRO Player** en *My games & apps*.
   - **Tip importante en Dev Mode:** Presiona el botón `View` sobre **KAIRO Player** en el menú de Xbox → *View details* → cambia **App type** a **App** (en lugar de *Game*) para que la música siga sonando en segundo plano mientras usas otros juegos o apps.

---

## 3. Controles del mando de Xbox

| Botón | Acción |
| :--- | :--- |
| **Stick Izquierdo / D-Pad** | Navegar por menús, pistas, álbumes y opciones |
| **A** | Seleccionar / Reproducir pista o álbum |
| **B** | Regresar / Volver a la barra lateral (sin cerrar la app) |
| **X** | Play / Pausa |
| **Y** | Abrir / Cerrar pantalla completa **Now Playing + Letras** |
| **LB / RB** | Cambiar entre secciones (`Inicio`, `Canciones`, `Álbumes`, `Cola`, `Conectar`, `USB`, `Now Playing`) |
| **LT / RT** | Pista anterior / Pista siguiente |
| **Stick Derecho ↑ / ↓** | Subir o bajar volumen |
| **View** | Ir directo a **KAIRO Connect (LAN)** |
| **Menu** | Ir directo a la **Cola de reproducción** |

---

## 4. Conectar con tu PC, Linux o Android (KAIRO Connect LAN)
- **Escuchar en Xbox (Stream):** Abre KAIRO Player en tu PC/Linux/Android en la misma red. En Xbox ve a **Conectar** (`View`), selecciona tu equipo y pulsa **Escuchar en Xbox** (introduce el PIN de 6 dígitos si lo solicita).
- **Control Remoto:** Pulsa **Control Remoto** para usar el control de Xbox como mando a distancia de tu PC/DAC (incluye presets de Ecualizador Paramétrico 64-bit).
- **Handoff desde PC/Android hacia Xbox:** En el banner superior de KAIRO Player Xbox verás la IP y el PIN de tu consola; desde tu PC/Android puedes pulsar **Pasar al dispositivo** para enviar la canción actual directo al Xbox.
- **USB directo:** Conecta una memoria USB (FAT32 / exFAT / NTFS) al Xbox con archivos `.flac`, `.wav`, `.mp3`, `.m4a`, `.aac`, `.ogg`, `.opus` o `.wma` y pulsa **Escanear USB**.
