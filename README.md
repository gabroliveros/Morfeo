# Morfeo

Morfeo es una app Android nativa que analiza audio localmente y guarda únicamente fragmentos que superan un detector acústico de voz o ronquidos. No transcribe conversaciones ni envía audio a servidores.

## Privacidad y almacenamiento

- El permiso de micrófono solo se solicita cuando se activa el monitoreo o se configura un horario.
- El monitoreo usa un servicio visible de Android y una notificación persistente.
- El detector procesa pequeños bloques en memoria; no mantiene una grabación continua en disco.
- Los fragmentos se cifran con AES-GCM mediante una clave de Android Keystore distinta por noche y se guardan en el almacenamiento privado de la app.
- El respaldo en la nube y la transferencia del dispositivo están desactivados para los datos de Morfeo.
- Al comenzar una nueva noche o borrar el reporte, se destruye la clave anterior y se eliminan los fragmentos internos. Android administra el almacenamiento flash y no permite garantizar la sobreescritura física de bloques.
- Cada fragmento del reporte tiene una casilla de selección. «Guardar seleccionados» permite elegir una carpeta y exportar allí únicamente los fragmentos marcados como WAV PCM (`.wav`) sin cifrar, a 44.1 kHz, 16 bits y estéreo. El audio interno continúa cifrado y guardado en formato mono de 16 kHz.
- No se solicitan permisos de Internet, contactos ni almacenamiento general.

## Detección y límites de Android

El detector combina energía, contenido espectral y periodicidad para descartar mejor tonos estables y ruido ambiental. Agrupa pausas breves y crea clips de hasta unos dos minutos. Sigue siendo una heurística acústica ligera, no un modelo médico ni un reconocedor de voz: puede omitir voces suaves o confundir sonidos parecidos con voz/ronquidos; el reporte no sirve para diagnosticar trastornos del sueño.

Al activar el horario, Morfeo prepara un servicio visible de Android mientras la app está abierta; la notificación indica que el micrófono sigue apagado. Las alarmas abren la captura a la hora de inicio y la detienen a la hora de fin. El detector solo guarda audio clasificado como voz o ronquido. El horario requiere conceder el acceso especial de alarmas exactas en Ajustes y permitir que el fabricante ejecute Morfeo en segundo plano. Si el teléfono se reinicia, abre Morfeo una vez para volver a preparar el servicio.

En teléfonos Tecno, configura Morfeo como aplicación permitida para el inicio automático y sin restricciones de batería, si esos controles aparecen en Ajustes. Si Android detiene el servicio o revoca el permiso del micrófono, el sistema puede impedir el inicio desde la alarma.

## Compilar

Requisitos: JDK 17 y Android SDK Platform 35. Desde la raíz del proyecto:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`. Copia ese archivo al teléfono e instálalo; al primer inicio, concede micrófono y notificaciones. Para usar el horario, permite además las alarmas exactas en Ajustes. Selecciona la carpeta Descargas (u otra ubicación visible) al guardar un clip. Los fragmentos internos permanecen cifrados en el espacio privado de la app y no aparecen como audios normales al conectar el teléfono por USB. La primera compilación descarga Gradle y las dependencias Android.

Para probar sin esperar al horario, desactívalo y pulsa «Comenzar a escuchar». Habla cerca del teléfono durante unos segundos y pulsa «Detener monitoreo»; el reporte se actualiza durante la prueba y al detenerla. La pantalla y la notificación muestran el tiempo y nivel de audio recibido, para distinguir una captura silenciosa de un evento no detectado. Solo aparecen fragmentos cuando el detector confirma voz o ronquido. Selecciona las casillas de los clips que quieras exportar, pulsa «Guardar seleccionados» y elige una carpeta. El botón de reproducción alterna entre reproducir y pausar. El texto «Horario desactivado» junto a las horas indica que estas son preferencias guardadas y no alarmas activas.

El APK generado usa firma de depuración, suficiente para instalarlo personalmente. Para reemplazar una instalación firmada con otra clave, desinstala primero la app anterior; los datos privados de Morfeo se borrarán.
