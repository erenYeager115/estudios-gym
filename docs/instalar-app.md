# Instalar la app en el móvil

La app no está en Google Play: se instala desde un fichero APK generado en este ordenador.

## 1. Generar el APK

Desde la carpeta `android`:

```powershell
.\gradlew.bat assembleRelease
```

El fichero queda en `android\app\build\outputs\apk\release\app-release.apk`.

## 2. Pasarlo al móvil

Cualquiera de estas vale:

- **Por cable:** conecta el móvil, elige «Transferencia de archivos» y copia el APK a la carpeta Descargas.
- **Por la nube:** súbelo a tu Google Drive y ábrelo desde el móvil.

## 3. Instalarlo

1. En el móvil, abre el APK desde la app Archivos (o Drive).
2. La primera vez, Android pedirá permitir **«Instalar apps desconocidas»** para esa app (Archivos o Drive). Actívalo solo para ella.
3. Pulsa **Instalar** y abre **Estudios Gym**.

Al abrirla por primera vez descarga el catálogo (unos 1 MB) y a partir de ahí solo los cambios. Funciona sin conexión con lo ya descargado.

## Actualizar la app

Genera el APK de nuevo e instálalo encima: se conservan el catálogo, los guardados y los PDF.

Esto funciona mientras el APK se genere **en este mismo ordenador**, porque va firmado con su clave local de desarrollo (`.android\debug.keystore` en tu carpeta de usuario). Si cambias de ordenador o borras esa clave, Android no dejará instalar encima: habría que desinstalar la app (perdiendo los guardados) e instalarla de nuevo. Si quieres evitarlo, guarda una copia de ese fichero.

## Si algo va mal

- **«El catálogo lleva más de 7 días sin actualizarse»:** el recopilador de GitHub no se está ejecutando. Revisa la pestaña *Actions* del repositorio.
- **«No se ha podido descargar el PDF»:** algunos servidores no entregan el PDF a apps. Usa «Abrir en la web».
- **«Hay una versión nueva del formato de datos»:** el recopilador ha cambiado de formato; genera e instala la app actualizada.
