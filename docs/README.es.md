# DouVoice

[简体中文](../README.md) | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [Español](README.es.md) | [Tiếng Việt](README.vi.md)

[Descargar el APK de la comunidad (Releases)](https://github.com/DejaVuGPT/DouVoice/releases) · [Registro de cambios (chino)](../CHANGELOG.md)

<!-- douvoice-v055:start -->
## Novedades de la versión 0.1.55

- **La aplicación ya no detiene el dictado al llegar a una duración fija.** Puedes detenerlo o cancelarlo. Se mantienen los límites del dispositivo, el sistema, el almacenamiento, la red y el servicio de transcripción. Los dictados largos pueden usar archivos temporales privados de la aplicación para la sesión en curso, sin añadirse a las grabaciones guardadas.
- **La aplicación ya no fija un plazo total para la revisión con IA.** Puedes cancelar mientras esperas. Siguen siendo posibles los errores de conexión, los límites del servicio, las respuestas incompletas y los tiempos de espera del proveedor.
- **Si falla la revisión con IA, no se inserta automáticamente la transcripción sin revisar.** La aplicación avisa del fallo. Desactivar la revisión para usar el texto directo es una decisión distinta.
- El dictado y el teclado de voz comparten el ajuste **Modo de revisión**. La revisión elimina palabrotas y muletillas innecesarias sin perder la actitud, el énfasis, las rectificaciones ni el sentido. Al dividir textos largos, se procura mantener juntas las correcciones y sus condiciones.
- La búsqueda de actualizaciones consulta [GitHub Releases](https://github.com/DejaVuGPT/DouVoice/releases) solo cuando la solicitas, sin descargar ni instalar nada automáticamente.

[Cambios de la 0.1.48 a la 0.1.55 (en chino)](../CHANGELOG.md)
<!-- douvoice-v055:end -->

## Versiones estándar y Plus

**La versión comunitaria 0.1.55 de Kotlin** comprende Estándar y Plus. Estándar es para dictado y grabación local; Plus añade OCR de capturas con doble toque en Android 14 o posterior (ARM64). Elige una sola variante. Consulta [Releases](https://github.com/DejaVuGPT/DouVoice/releases) para ver las descargas disponibles.



**La versión estándar** conserva el dictado, la revisión con IA y la grabación local, sin biblioteca OCR ni permiso para capturar ventanas. **Plus** añade la extracción de texto con un toque doble en móviles ARM64 con Android 14 o posterior. Incluye [Google ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) para reconocer texto en chino e inglés sin conexión. La biblioteca detecta bloques, líneas y posiciones; DouVoice muestra texto para copiar, sin traducir ni reescribir. DouVoice no guarda ni sube la captura. Google puede recibir métricas de uso y rendimiento, según sus [condiciones y privacidad](https://developers.google.com/ml-kit/terms). La espera de la revisión ya no depende de cuánto dure la grabación.

**DouVoice es un método de entrada por voz con IA para Android.** Permite dictar informes de errores, pasos de prueba y notas técnicas en vez de teclearlos en el teléfono. También sirve para notas y mensajes del día a día.

Está pensado principalmente para el chino hablado y usa IA para reconocer la voz. Toca el botón flotante, habla e inserta el resultado en el campo de texto activo. Conserva tu teclado habitual y nunca envía mensajes automáticamente. Admite términos de referencia para el reconocimiento, correcciones locales y una revisión opcional en la nube.

## Por qué lo hice

Quería dar menos toques al escribir en un chat. Selecciono el campo del mensaje y toco el botón flotante para hablar, sin abrir los controles de voz del teclado. El texto vuelve al mismo campo como borrador. Probé Wispr Flow y Typeless, pero por la frecuencia con que los uso no me compensaba pagar una suscripción. A veces el teclado de WeChat reconoce mejor lo que digo, pero prefiero el flujo más corto. El código es gratuito; los servicios opcionales en la nube pueden cobrar por el uso de su API.

**Pruebas en dispositivos: solo en un teléfono Motorola (moto) de Lenovo.** En ese teléfono se comprobó la inserción de texto en X y WeCom. No se han probado otros modelos ni se garantiza la compatibilidad con otras aplicaciones.

## Compilación y privacidad

Abre el proyecto en Android Studio con JDK 17, Android SDK 35 y Gradle 8.11.1. El botón flotante requiere Android 13 o posterior. Concede acceso al micrófono y al servicio de accesibilidad y prueba primero en una aplicación de notas. Usa tus propias claves de API. Si activas los servicios en la nube, el proveedor de transcripción recibe el audio actual y el de revisión recibe el texto actual. El código público no incluye claves, tokens, grabaciones, diagnósticos de dispositivos ni claves de firma del responsable del proyecto. Tampoco importa configuraciones privadas.

## Referencias y problemas habituales

**Echo** inspiró la transcripción de Qwen durante la grabación, la revisión opcional por separado y el vocabulario en ambas etapas. DouVoice puede reintentar con el audio de la sesión que siga en memoria, sin guardar un archivo de grabaciones a largo plazo. [Diseño de Echo](https://github.com/robbin/echo/blob/main/docs/design.md)

**Wispr Flow** inspiró el botón flotante sin cambiar de teclado, la eliminación de muletillas, las rectificaciones al hablar y el diccionario personal. DouVoice solo inserta borradores; no observa ediciones de otras aplicaciones ni sincroniza el diccionario. [Botón flotante](https://docs.wisprflow.ai/articles/2809924024-Android-Download-%26-Installation-Guide) · [Formato y rectificaciones](https://docs.wisprflow.ai/articles/5373093536-How-do-I-use-Smart-Formatting-%26-Backtrack)

- Si no aparece el botón, comprueba los permisos de micrófono y accesibilidad y prueba en una aplicación de notas.
- Si el texto no se inserta, vuelve al campo original y toca el botón si aparece el aviso, o copia el borrador guardado.
- Añade términos o correcciones con contexto y comprueba las medidas y versiones: la revisión no puede recuperar una cifra mal reconocida.
- Si tarda o no cambia el texto, revisa el estado y los diagnósticos locales. No compartas claves, grabaciones ni conversaciones.

## Historial de desarrollo

| Etapa | Problema y solución |
| --- | --- |
| 0.1.1 | Se añadió un botón flotante opcional sin sustituir el teclado activo. |
| 0.1.12 | Al interrumpirse la conexión podían perderse fragmentos. Se separó la captura del envío para reenviar el audio guardado en memoria tras reconectar. |
| 0.1.13–0.1.17 | Se recuperó la revisión del dictado completo, se añadieron diagnósticos locales y se evitó poner un punto al final de frases cortas. Se protegieron números, versiones y negaciones. |
| 0.1.18–0.1.23 | Se añadieron correcciones locales de términos. En algunos casos había texto, pero no se insertaba al cerrar el panel de grabación. Los diagnósticos señalaron que la conexión con el editor no se restablecía. La versión 0.1.23 vuelve a pedir el foco solo si confirma que es el mismo campo vacío. |
| Edición pública | Se preparó una copia limpia del código de la versión 0.1.23, sin conversaciones de desarrollo, audios ni diagnósticos originales. |

## Agradecimientos y mantenimiento

Inspirado en [Echo, del profesor Fan (范老师)](https://github.com/robbin/echo), y [Wispr Flow](https://wisprflow.ai/). Es un proyecto personal: lo actualizo según mis necesidades, mi forma de usarlo y el tiempo disponible. Se agradecen los avisos, pero no se garantizan respuestas, correcciones ni plazos. No publiques claves, grabaciones ni conversaciones.

Licencia del código: [Apache 2.0](../LICENSE). [Borrador del tema fijado](DISCUSSION.md).

[DouVoice original UI/VI design kit](design/README.md).

La captura por micrófono no requiere clave. Para reconocimiento en directo, usa la clave de Alibaba Model Studio con `qwen3-asr-flash-realtime`. Para la revisión opcional, usa OpenCode Go con `qwen3.8-flash` o DeepSeek con `deepseek-flash`, cada uno con su propia clave. Consulta las direcciones y los requisitos en la [guía de API](API-SETUP.md).

## Proxy y enrutamiento por aplicación

Si usas un proxy, desactiva el enrutamiento por aplicación en el cliente mientras pruebas la lista de modelos o la revisión con IA. No excluyas DouVoice del proxy. Puedes restaurar tus reglas después. DouVoice se conecta desde el teléfono al proveedor elegido, sin un servidor intermediario propio.

## Grabación local y tamaño del botón

Toca para dictar o mantén pulsado 3 segundos para iniciar una grabación local. Detén la grabación y elige si quieres guardarla o borrarla. Puedes reproducir o exportar el audio guardado, sin subirlo ni transcribirlo automáticamente. Al bloquear el móvil o salir de la pantalla de grabación se descarta el audio no guardado. A partir de la versión 0.1.34, puedes ajustar el diámetro del botón de 48 a 76 dp con un control deslizante en Apariencia y gestos. Arrastra para ver el cambio y suelta para guardarlo. La actualización conserva el tamaño anterior.
