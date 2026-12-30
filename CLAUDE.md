# Proyecto Gimnasio — léeme primero

App Android de gimnasio (Kotlin, Jetpack Compose, Room) que empezó como «Estudios Gym» (estudios científicos) y se está ampliando a una app completa. El dueño es un estudiante que escribe en **español**: responde siempre en español.

**El estado actual, el plan y cómo continuar están en [`docs/ESTADO.md`](docs/ESTADO.md). Léelo antes de tocar nada.**

## Reglas que no se discuten

- **Hay un móvil real conectado al ordenador con datos del usuario.** Nunca ejecutes `adb`, `connectedDebugAndroidTest` ni nada que toque un dispositivo sin `ANDROID_SERIAL=emulator-5554` (o `adb -s emulator-5554`). Las pruebas instrumentadas desinstalan la app y borrarían esos datos. El emulador (AVD `Medium_Phone_API_37.0`) ya suele estar en marcha; no lo reinicies sin necesidad.
- **No hagas `git push` ni fusiones ramas sin preguntar.** Todas las ramas de trabajo están subidas a GitHub (desde el 2026-12-29), pero ninguna está fusionada en `main`. El repositorio es **público**: antes de cada subida, comprueba que no lleve datos privados.
- **Gratis y sin costes de funcionamiento:** nada de servidores, servicios de pago, análisis ni red nueva. Los datos del usuario no salen del móvil (salvo la copia de seguridad de Android y la exportación que él pida).
- **No gastes créditos ni actives uso de pago.** El modelo `fable` pide créditos: usa `sonnet` para implementar y revisar y `opus` para la revisión final.
- **Descargas:** pide permiso al usuario antes de descargar nada (nombre, origen y tamaño). Los permisos anteriores fueron solo para esos archivos y esa sesión.
- No versiones `.idea/`, `android/gradle/gradle-daemon-jvm.properties`, ni archivos descargados (zip de OpenPowerlifting, zip de BodyParts3D…).
- Interfaz en español; identificadores en inglés; comentarios en español. Solo kg, decimales con coma.
- Los cambios estéticos que el usuario quiere (colores, tipografías, iconos) **se hacen al final**, en una ronda de revisión; los que cambien la disposición, que se los diga pronto. Todavía no los ha descrito: pregúntale al terminar la fase 3 o 4.
- Los rangos de fuerza son siempre una **estimación**; nunca animes a probar el máximo.
- Mensajes de commit terminan con `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` (o el modelo que corresponda).
- Al acabar un bloque de trabajo, en el mensaje final lista **todas las decisiones que tomaste por tu cuenta, con lo que cuesta si estaban mal** (el usuario las revisa y rehace lo que no le guste).

## Cómo se trabaja

Flujo de la extensión «superpowers»: diseño (`docs/superpowers/specs/`) → aprobación del usuario → plan (`docs/superpowers/plans/`) → ejecución con un subagente por tarea + un revisor por tarea + revisión final → tanda de arreglos. Los historiales de decisiones están en `docs/historial-sdd/`. Detalles en `docs/ESTADO.md`.

Órdenes habituales (desde `android/`): `./gradlew testDebugUnitTest`, `./gradlew assembleDebug assembleRelease`. El APK de release queda en `android/app/build/outputs/apk/release/app-release.apk`. Para manejar el emulador: `tools/emulador/ui.py`.
