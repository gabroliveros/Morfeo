# Morfeo

Morfeo es una app Android nativa, modular y sin conexión de red. Analiza audio en el teléfono y guarda únicamente fragmentos que superan un detector acústico local de voz o ronquidos. No transcribe conversaciones ni envía audio a servidores.

## Privacidad y almacenamiento

- El permiso de micrófono solo se solicita cuando se activa el monitoreo o se configura un horario.
- El monitoreo usa un servicio visible de Android y una notificación persistente.
- El detector procesa pequeños bloques en memoria; no mantiene una grabación continua en disco.
- Los fragmentos se cifran con AES-GCM mediante una clave de Android Keystore distinta por noche y se guardan en el almacenamiento privado de la app.
- El respaldo en la nube y la transferencia del dispositivo están desactivados para los datos de Morfeo.
- Al comenzar una nueva noche o borrar el reporte, se destruye la clave anterior y se eliminan los fragmentos internos. Android administra el almacenamiento flash y no permite garantizar la sobreescritura física de bloques.
- «Guardar» exporta una copia WAV sin cifrar únicamente al destino elegido por la persona usuaria.
- No se solicitan permisos de Internet, contactos ni almacenamiento general.

## Detección y límites de Android

El detector es una heurística acústica ligera, no un modelo médico ni un reconocedor de voz. Puede omitir sonidos o confundir otros sonidos con voz/ronquidos; el reporte no sirve para diagnosticar trastornos del sueño.

Android exige que el micrófono funcione mediante un servicio en primer plano y puede impedir que una alarma inicie un servicio de micrófono mientras la app está en segundo plano. Morfeo avisa si el sistema bloquea el inicio; en ese caso se debe abrir la app y comenzar el monitoreo manualmente. El horario exacto también requiere conceder el acceso especial de alarmas exactas en Ajustes.

## Compilar

Requisitos: JDK 17 y Android SDK Platform 35. Desde la raíz del proyecto:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`. Copia ese archivo al teléfono e instálalo; al primer inicio, concede micrófono y notificaciones. Para usar el horario, permite además las alarmas exactas en Ajustes. La primera compilación descarga Gradle y las dependencias Android.

El APK generado usa firma de depuración, suficiente para instalarlo personalmente. Para distribuir una versión de producción, debe firmarse con una clave propia y protegida; nunca se debe incluir una clave privada en el repositorio.
