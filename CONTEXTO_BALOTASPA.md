# Contexto de BalotasPa

## Proyectos

- Original: `C:\Users\georg\LotoSystem`. No modificarlo para desarrollar BalotasPa.
- Copia de referencia: `C:\Users\georg\BalotasPa`. Se copiaron los archivos versionados y el estado actual de sus archivos, sin copiar `.git`, dependencias, compilaciones ni configuraciones locales de Firebase.
- Firebase nuevo: https://console.firebase.google.com/project/balotaspa-5061a/overview?hl=es-419
- La APK nativa se conecta directamente a Authentication y Firestore del proyecto nuevo. El Hosting sirve únicamente el `version.json` del actualizador; las APK se distribuyen mediante GitHub Releases. Las funciones no se han desplegado.

## Objetivo

Crear una aplicación **Android nativa en Kotlin**, independiente de la original, llamada BalotasPa. El usuario quiere reproducir las pantallas y funciones relevantes de la app original, no simplemente una interfaz web dentro de Capacitor.

La carpeta actual conserva la copia de referencia de la aplicación Capacitor existente. `android-native` contiene la aplicación independiente en Kotlin con interfaz Compose, sin WebView: capa de datos en `core\` (Firebase, reglas de negocio y premios, con pruebas unitarias), componentes y tema en `ui\`, armazón (login, cabecera, barra inferior, menú lateral) en `ui\AppShell.kt`, pantallas en `ui\pages\` (Ventas, Historial, Resultados, Reportes, Ganadores con escáner QR, Liquidaciones con calendario, Panel del negocio y Configuración) e impresión Bluetooth ESC/POS en `print\`. Compila y genera `app\build\outputs\apk\debug\app-debug.apk`; falta la prueba en dispositivo real con Firebase e impresora. El identificador definitivo previsto es `com.byrios.balotaspa`; la compilación de desarrollo usa un sufijo para no sobrescribir la copia anterior.

## Funcionalidad solicitada

- Un único sorteo, editable en ajustes: nombre, hora de cierre y hora del sorteo.
- Activar o desactivar el sorteo según se necesite.
- Se conserva la marca fija de BalotasPa, sin carga de logos PNG. Compartir tickets como imagen sigue disponible.
- Solo vender chances de dos cifras; el respaldo se mide en piezas por usuario, número y fecha del sorteo. Superarlo no bloquea la venta.
- Los ajustes de premios deben estar en precios, dentro de configuración.
- No incluir combinaciones, billetes ni utilidad fantasma.
- No incluir las secciones Finanzas, Cierres ni Listas, ni el rol de vendedor independiente.
- No crear ni vender sorteos especiales. Sus registros anteriores se conservan para consultar el historial y registrar resultados de ventas pendientes.
- Conservar configuraciones, liquidaciones, historial, reportes, resultados, usuarios y comisiones, archivos, precios, dispositivos y «cómo va el negocio», además de las funciones pertinentes de la original.
- Solo hay dos perfiles: Admin (`CEO` en Firebase) y Vendedor (`VENDEDOR`). El vendedor consulta y vende únicamente sus propios datos; no administra usuarios, resultados ni configuración sensible. Puede consultar sorteos, resultados y precios operativos para procesar sus ventas, y cambiar su propio nombre, PIN y contraseña.
- El escáner de Ganadores debe consultar tickets ganadores o no, actuales y anteriores conservados. Una vez desplegados la función y la configuración de índices, se eliminan los tickets y archivos de ventas con fecha válida a partir de los 90 días; los resúmenes diarios se eliminan desde 90 días después de terminar su día de negocio, junto con sus subcolecciones. Los datos ya eliminados no pueden recuperarse desde la app. Las copias de seguridad o exportaciones externas requieren su propia política de eliminación.

## Estado técnico

- La copia se desconectó de Firebase original. La vista web y el proyecto nativo usan configuraciones locales del proyecto Firebase nuevo.
- La sincronización de hora de la copia usa el Hosting del proyecto Firebase configurado, no el del original.
- Se cambiaron el nombre visible y el identificador de aplicación en la copia. La estructura nativa existente sigue siendo la de Capacitor y conserva su namespace Java original.
- Se instalaron dependencias de la copia y se comprobó que la compilación web funciona. Las funciones y el Hosting del Firebase independiente aún no se han desplegado.
- Se han retirado las secciones Finanzas, Utilidad fantasma, Cierres y Listas y el rol de vendedor independiente.
- El proyecto nativo incluye Bluetooth clásico para impresoras ESC/POS genéricas, con solicitud de permisos, elección de papel y prueba. Necesita validación en un Android real con impresora; no se garantiza compatibilidad con BLE ni con protocolos distintos de ESC/POS.
- Se registraron con autorización las aplicaciones Android de producción y de pruebas en Firebase y se descargaron sus configuraciones localmente. Se implementó el acceso con Firebase Authentication y validación del perfil administrador en Firestore; se compiló en el APK de prueba, pero falta probarlo en Android. El correo de `admin01` se toma de `.env.local` al compilar y se incluye en el APK, por lo que no es secreto.
- La configuración nativa permite gestionar un sorteo normal en Firestore sin borrar datos antiguos. Falta validar los flujos en un dispositivo real.
- Calendario nativo 0.4.0: en Configuración › Sorteos se eligen de una a cinco fechas del mismo sorteo. La fecha activa se conserva al editar el calendario. La preventa acumula ventas, comisiones, límites, excedentes e historial hasta el sorteo. Se bloquean las jugadas al cierre en esa fecha y a las 00:00 de Panamá lo jugado pasa a Archivos sin borrar los tickets. Sin próxima fecha, no se reabre la venta. Los tickets imprimen la fecha del sorteo junto al nombre. Actualizar todos los teléfonos antes de activar la agenda.
- En Android y en la web, las ventas nuevas son de chances de dos cifras para un único sorteo abierto, sin venta múltiple. Configuración conserva los precios y premios de chance, sin opciones de palé ni billete ni carga de logo PNG. Historial muestra todos los tickets sin filtros por modalidad, incluidos los anteriores. Editar o reutilizar se limita a un grupo de chances válido; se mantienen las demás jugadas de los tickets antiguos y sus cálculos de premios.
- Las reglas por rol ya están publicadas en `balotaspa-5061a`. Los nueve índices requeridos están en estado `READY`. La APK verifica el perfil contra el servidor al entrar y limpia los datos al cambiar de cuenta o rol.
- Configuración › Respaldos sustituye Límites y los campos anteriores de Usuarios. Permite fijar una cantidad por usuario o aplicarla a todos, sin crear un fondo compartido. Se conserva primero el antiguo umbral personal de excedente y, en su defecto, el límite personal por número (no el total). Un cambio rige en el sorteo abierto o desde el siguiente si ya cerró; no modifica lo respaldado ayer. Cero explícito en el nuevo ajuste deja todo como excedente.
- El respaldo se consume en orden de venta por vendedor, sorteo, fecha y número. Un ticket que cruza el respaldo se divide conservando su precio, premio y tasa de comisión. Reportes solo muestra chances: el Admin ve Principal global o por usuario; el vendedor alterna entre Principal y sus propios Excedentes y puede compartir las cantidades por texto. No hay filtros de Total ni cortes. Las tablas financieras y las liquidaciones solo suman el principal de cada usuario.
- Liquidaciones reúne el sorteo actual y las fechas anteriores, incluida la preventa y los archivos antiguos. Pantalla, PDF e imagen comparten el usuario, la fecha y los centavos liquidados. Se leen los premios históricos por jugada sin reescribir los tickets. El cliente conserva su premio total en Ganadores, ticket y QR; el historial del vendedor identifica qué parte del premio es Principal y cuál es Excedente.
- Al cerrar el sorteo (hora de cierre, resultados registrados o sorteo desactivado) nadie, ni el Admin, puede registrar, modificar ni eliminar ventas: el botón muestra «SORTEO CERRADO», la app rechaza la operación y las reglas publicadas la rechazan en el servidor. Después del cierre el Admin solo puede guardar premios al registrar o quitar resultados y recalcular comisiones, sin cambiar total, sorteo, cantidad de jugadas, subtotal, cliente, vendedor, hora ni secuencia.
- Pasaron doce pruebas de permisos en el emulador local aislado, incluidas las reglas nuevas para resultados de días anteriores. Los ajustes de la versión 0.3.0 archivan y limpian resultados por fecha comercial, permiten filtrar reportes por usuario y compartir reportes sin excedentes, y configuran umbrales de excedente por usuario. El código y las reglas están desplegados; la APK 0.3.0 se compiló y publicó. No se probó en un dispositivo real. La limpieza antes de entregar al cliente sigue pendiente; estos ajustes no borraron datos y TTL sigue desactivado.
- Las ventas nativas no necesitan los antiguos contadores de límites para vender. Mantienen las validaciones de cierre, traslado de fecha, permisos y jugadas válidas. Las colecciones y los tickets anteriores se conservan.
- En Configuración › Usuarios, cada perfil puede activar un límite opcional de piezas por número y sorteo. Si está apagado, el usuario queda sin restricción. Antes de registrar o modificar una venta limitada, la app consulta en el servidor las ventas vigentes de ese usuario y bloquea la operación si no puede verificarlas.
- Actualizaciones automáticas (solo la APK de release `com.byrios.balotaspa`): al abrir o volver a la app (como máximo cada 15 minutos, sin lecturas de Firestore) consulta `https://balotaspa-5061a.web.app/android/version.json`. Si hay un `versionCode` mayor muestra el aviso, descarga la APK, verifica tamaño, SHA-256, paquete y versión, y abre el instalador de Android; el usuario confirma y la primera vez debe permitir «Instalar apps desconocidas» para BalotasPa. Por defecto son obligatorias (`minVersionCode`). La compilación de pruebas `.nativepreview` no se actualiza.
- Firma: Android solo instala actualizaciones firmadas con la misma clave. La keystore está fuera del repo en `C:\Users\georg\BalotasPa-firma` (con copia de `keystore.properties`); `android-native\keystore.properties` está en `.gitignore`. Respaldar esa carpeta: si se pierde, ningún teléfono podrá actualizarse y habrá que desinstalar e instalar a mano en todos.
- Publicar una versión: subir `versionCode` y `versionName` en `android-native\app\build.gradle.kts`, subir ese commit a `main` y, desde `android-native`, ejecutar `.\publish-update.ps1 -Notes "Qué cambió" -Deploy` (`-Optional` para no obligar). Compila el release firmado, verifica certificado, paquete y versión, sube la APK como asset de GitHub Release `v<versionName>`, publica solo `version.json` en Firebase Hosting y verifica el manifiesto y el SHA-256. Si `gh` no está autenticado, ejecutar `gh auth login`. El repositorio debe permanecer público para que la APK pueda descargarse desde los teléfonos.
- Hosting en Spark rechaza APK, pero permite `version.json`; por eso las APK se guardan en GitHub Releases y Hosting solo anuncia la URL pública. El manifiesto de 0.3.0 está publicado y verificado, con descarga pública desde el release `v0.3.0`. La URL del manifiesto integrada en 0.2.0 es fija y sirve para recibir la actualización sin recompilar la app instalada.
- El repositorio `balotaspa-byte/balotaspa` es público: el código que se suba allí será visible para cualquiera.
- La primera versión de release (0.2.0, code 2) se instala a mano una sola vez; una vez publicado el manifiesto, las APK release instaladas consultan la actualización, descargan desde GitHub y muestran el instalador Android para confirmar. Conviene desinstalar antes la de pruebas `.nativepreview`, que es otra app.
- La primera APK fue de prueba, firmada con la clave de depuración (`com.byrios.balotaspa.nativepreview`, 0.1.0). Las APK release 0.2.0 y 0.3.0 usan la firma propia y el identificador definitivo. La versión 0.3.0 compiló; las pruebas unitarias seleccionadas y las doce pruebas de reglas pasaron, pero no se probó en un dispositivo real.
- La vista previa web se conserva durante la migración. No se eliminó ningún acceso web. Se desplegaron reglas de Firestore y el manifiesto Android 0.3.0 en Hosting.
- La consulta de QR en la vista web y el escáner nativo buscan tickets activos y archivados. Las funciones de archivo y su política de caducidad aún no se han desplegado en el Firebase nuevo.

## Precauciones para continuar

- Trabajar únicamente en BalotasPa y no usar el proyecto Firebase original.
- Antes de configurar Firebase o desplegar servicios, confirmar la configuración y las operaciones con el usuario. No copiar credenciales ni datos del proyecto anterior.
- Revisar la implementación original para mantener las reglas de negocio y definir con el usuario los detalles que no estén claros.
