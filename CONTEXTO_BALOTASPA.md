# Contexto de BalotasPa

## Proyectos

- Original: `C:\Users\georg\LotoSystem`. No modificarlo para desarrollar BalotasPa.
- Copia de referencia: `C:\Users\georg\BalotasPa`. Se copiaron los archivos versionados y el estado actual de sus archivos, sin copiar `.git`, dependencias, compilaciones ni configuraciones locales de Firebase.
- Firebase nuevo: https://console.firebase.google.com/project/balotaspa-5061a/overview?hl=es-419
- La APK nativa se conecta directamente a Authentication y Firestore del proyecto nuevo. El Hosting queda reservado para el `version.json` del actualizador; todavía no se ha publicado nada en él. Las funciones no se han desplegado.

## Objetivo

Crear una aplicación **Android nativa en Kotlin**, independiente de la original, llamada BalotasPa. El usuario quiere reproducir las pantallas y funciones relevantes de la app original, no simplemente una interfaz web dentro de Capacitor.

La carpeta actual conserva la copia de referencia de la aplicación Capacitor existente. `android-native` contiene la aplicación independiente en Kotlin con interfaz Compose, sin WebView, que replica la web: capa de datos en `core\` (Firebase, reglas de negocio y premios, con pruebas unitarias), componentes y tema en `ui\`, armazón (login, cabecera, barra inferior, menú lateral) en `ui\AppShell.kt`, pantallas en `ui\pages\` (Ventas, Historial, Resultados, Reportes, Ganadores con escáner QR, Archivos, Liquidación, Panel del negocio y Configuración) e impresión Bluetooth ESC/POS en `print\`. Compila y genera `app\build\outputs\apk\debug\app-debug.apk`; falta la prueba en dispositivo real con Firebase e impresora. El identificador definitivo previsto es `com.byrios.balotaspa`; la compilación de desarrollo usa un sufijo para no sobrescribir la copia anterior.

## Funcionalidad solicitada

- Un único sorteo, editable en ajustes: nombre, hora de cierre y hora del sorteo.
- Activar o desactivar el sorteo según se necesite.
- Se conserva la marca fija de BalotasPa, sin carga de logos PNG. Compartir tickets como imagen sigue disponible.
- Solo vender chances de dos cifras, con las reglas de la aplicación original y con límites de venta configurables (en piezas, por número y total, por sorteo y día).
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
- La configuración nativa permite gestionar un sorteo normal en Firestore sin borrar datos antiguos. Las nueve pantallas están implementadas; falta validar sus flujos en un dispositivo real.
- En Android y en la web, las ventas nuevas son de chances de dos cifras para un único sorteo abierto, sin venta múltiple. Configuración conserva los precios y premios de chance, sin opciones de palé ni billete ni carga de logo PNG. Historial muestra todos los tickets sin filtros por modalidad, incluidos los anteriores. Editar o reutilizar se limita a un grupo de chances válido; se mantienen las demás jugadas de los tickets antiguos y sus cálculos de premios.
- Las reglas por rol ya están publicadas en `balotaspa-5061a` y se verificó que coinciden con las probadas localmente; sustituyen el bloqueo provisional exclusivo del CEO. Los nueve índices requeridos están en estado `READY`. La APK verifica el perfil contra el servidor al entrar y limpia los datos al cambiar de cuenta o rol. Los excedentes privados se guardan en `drawAdminSettings`, accesible solo al administrador; no se incluyen en los sorteos públicos.
- Al cerrar el sorteo (hora de cierre, resultados registrados o sorteo desactivado) nadie, ni el Admin, puede registrar, modificar ni eliminar ventas: el botón muestra «SORTEO CERRADO», la app rechaza la operación y las reglas publicadas la rechazan en el servidor. Después del cierre el Admin solo puede guardar premios al registrar o quitar resultados y recalcular comisiones, sin cambiar total, sorteo, cantidad de jugadas, subtotal, cliente, vendedor, hora ni secuencia.
- Pasaron diez pruebas de permisos en un emulador local aislado. El bloqueo al cierre está en las reglas publicadas y en la APK de release 0.2.0, que aún no se ha probado en un dispositivo real. La aplicación sigue conectada al Firebase real. La limpieza antes de entregar al cliente es una operación futura: estos ajustes no borraron datos y se verificó que TTL sigue desactivado.
- Límites de venta (solo en la app nativa; la web no los aplica). Se miden en piezas de chance por sorteo y día comercial; 0 o vacío = sin límite. El Admin los configura en Configuración › Límites: «Por vendedor» es el cupo por defecto de cada usuario (Admin incluido) y «General» suma las ventas de todos. En Configuración › Usuarios, el límite individual reemplaza al cupo por defecto (vacío = usa el global, 0 = sin límite). Al superar un límite la app rechaza la jugada y muestra lo disponible; bajo NÚMERO se ve «Disponible: X» o «BLOQUEADO». Reducir o mantener una venta nunca se bloquea.
- Costo de los límites: el límite por vendedor se calcula con los tickets ya cargados en la app (0 lecturas extra). El general usa `saleCounters/{sorteo}_{fecha}` solo mientras está activo: cada venta que suma piezas hace una transacción (≈1 lectura + 1 escritura extra) y necesita conexión; al abrir Ventas el vendedor lee el contador una vez. Al guardar los límites, el Admin reconstruye el contador del día con sus tickets en memoria, y «reiniciar ventas» lo borra. La validación es de la app, no del servidor.
- La regla de `saleCounters` está publicada en `balotaspa-5061a` y pasó las pruebas del emulador (10 en total). Todos los teléfonos deben usar una versión con límites: las APK anteriores no actualizan el contador general.
- Actualizaciones automáticas (solo la APK de release `com.byrios.balotaspa`): al abrir o volver a la app (como máximo cada 15 minutos, sin lecturas de Firestore) consulta `https://balotaspa-5061a.web.app/android/version.json`. Si hay un `versionCode` mayor muestra el aviso, descarga la APK, verifica tamaño, SHA-256, paquete y versión, y abre el instalador de Android; el usuario confirma y la primera vez debe permitir «Instalar apps desconocidas» para BalotasPa. Por defecto son obligatorias (`minVersionCode`). La compilación de pruebas `.nativepreview` no se actualiza.
- Firma: Android solo instala actualizaciones firmadas con la misma clave. La keystore está fuera del repo en `C:\Users\georg\BalotasPa-firma` (con copia de `keystore.properties`); `android-native\keystore.properties` está en `.gitignore`. Respaldar esa carpeta: si se pierde, ningún teléfono podrá actualizarse y habrá que desinstalar e instalar a mano en todos.
- Publicar una versión: subir `versionCode` y `versionName` en `android-native\app\build.gradle.kts` y, desde `android-native`, ejecutar `.\publish-update.ps1 -Notes "Qué cambió"` (`-Optional` para no obligar). Compila el release firmado, verifica certificado, paquete y versión, y deja la APK y `version.json` en `update-site\public\android\`. `-Deploy` sube esa carpeta a Hosting (nunca el `firebase.json` raíz, cuyo `dist` es la web vieja) y comprueba el manifiesto y el SHA-256 publicados.
- **Pendiente:** el plan gratuito Spark rechaza archivos APK en Hosting («Executable files are forbidden on the Spark billing plan»); el `version.json` sí se permite. Por eso `-Deploy` falla y no hay ninguna actualización publicada. El usuario decidirá más adelante dónde alojar la APK: GitHub Releases público (con `apk` del `version.json` como URL https absoluta; la app la acepta y sigue la redirección) o el plan Blaze. La URL del manifiesto incluida en la 0.2.0 sirve en ambos casos, sin recompilar. Mientras no haya nada publicado, la app no encuentra el manifiesto y no muestra ningún aviso.
- El repositorio `balotaspa-byte/balotaspa` es público: el código que se suba allí será visible para cualquiera.
- La primera versión de release (0.2.0, code 2) se instala a mano una sola vez y conviene desinstalar antes la de pruebas `.nativepreview`, que es otra app.
- La primera APK fue de prueba, firmada con la clave de depuración (`com.byrios.balotaspa.nativepreview`, 0.1.0). La de release 0.2.0 usa la firma propia y el identificador definitivo. La compilación y las pruebas unitarias pasaron, pero aún no se ha probado en un dispositivo real.
- La vista previa web se conserva durante la migración. No se ha eliminado ningún acceso web ni se ha publicado nada en Hosting; los despliegues incluyeron solo reglas e índices de Firestore.
- La consulta de QR en la vista web y el escáner nativo buscan tickets activos y archivados. Las funciones de archivo y su política de caducidad aún no se han desplegado en el Firebase nuevo.

## Precauciones para continuar

- Trabajar únicamente en BalotasPa y no usar el proyecto Firebase original.
- Antes de configurar Firebase o desplegar servicios, confirmar la configuración y las operaciones con el usuario. No copiar credenciales ni datos del proyecto anterior.
- Revisar la implementación original para mantener las reglas de negocio y definir con el usuario los detalles que no estén claros.
