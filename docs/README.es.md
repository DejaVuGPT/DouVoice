# DouVoice

[简体中文](../README.md) | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [Español](README.es.md) | [Tiếng Việt](README.vi.md)

DouVoice es una herramienta de dictado para Android pensada principalmente para el chino. Toca el botón flotante, habla e inserta el resultado en el campo de texto activo. Conserva tu teclado habitual y nunca envía mensajes automáticamente. Admite términos de referencia para el reconocimiento, correcciones locales y una revisión opcional en la nube.

**Pruebas en dispositivos: solo en un teléfono Motorola (moto) de Lenovo.** En ese teléfono se comprobó la inserción de texto en X y WeCom. No se han probado otros modelos ni se garantiza la compatibilidad con otras aplicaciones.

## Compilación y privacidad

Abre el proyecto en Android Studio con JDK 17, Android SDK 35 y Gradle 8.11.1. El botón flotante requiere Android 13 o posterior. Concede acceso al micrófono y al servicio de accesibilidad y prueba primero en una aplicación de notas. Usa tus propias claves de API. Si activas los servicios en la nube, el proveedor de transcripción recibe el audio actual y el de revisión recibe el texto actual. El código público no incluye claves, tokens, grabaciones, diagnósticos de dispositivos ni claves de firma del responsable del proyecto. Tampoco importa configuraciones privadas.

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
