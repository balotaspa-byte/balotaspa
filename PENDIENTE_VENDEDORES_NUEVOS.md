# Posible ajuste: vendedores nuevos con arreglo por sorteo

Nota: propuesta histórica de la copia de referencia. No está vigente para BalotasPa:
la sección Cierres fue eliminada y este diseño debe revisarse antes de aplicarlo.

Estado: SOLO PLANEADO. No se ha modificado ningún código.
Fecha: 2026-10-22

## Problema
Los vendedores nuevos deben pagar/arreglar con el CEO antes de que se envíe el cierre de cada sorteo.
El CEO envía ese cierre a quien le respalda las listas; si un vendedor no pagó y su venta va en el cierre,
el CEO asume ese gasto. Hoy Cierres y Liquidación leen los mismos tickets, así que excluir en una sola
pantalla dejaría la liquidación global del día incoherente.

## Decisiones tomadas
- El vendedor debe pagar ANTES de que el CEO envíe el cierre completo de ese sorteo.
- Una vez enviado el cierre de ese sorteo, queda bloqueado: no se incluye a nadie después.
- Las ventas de vendedores sin arreglar simplemente no aparecen (sin sección de "pendientes").
- Las restricciones las define el admin por vendedor (qué puede vender y qué no).
- La hora de cierre de los sorteos es igual para todos (no hay horario distinto por vendedor).

## Diseño propuesto (3 piezas independientes, probar cada una antes de seguir)
1. Restricciones por vendedor
   - Campo opcional en `User` (src/store/useStore.ts): juegos permitidos (ej. solo CHANCE).
   - Sin el campo, el usuario se comporta igual que hoy (CEO y usuarios actuales no cambian).
   - Se aplica en la pantalla de ventas (ocultar juegos) y en la validación al vender.
   - Se edita en Configuración > Usuarios (solo admin/CEO).
2. "Arreglado" por sorteo y día
   - Registro aparte de los tickets: sorteo + día + vendedor + arreglado sí/no (+ cierre enviado/bloqueado).
   - Vendedores marcados "requiere arreglo" empiezan sin arreglar; CEO y demás cuentan siempre.
   - En Cierres: lista de esos vendedores con interruptor por sorteo antes de enviar.
3. Filtro compartido
   - Una sola función que decide si un ticket cuenta para un sorteo.
   - La usan Cierres (ClosuresPage), Liquidación global (SettlementPage), estadísticas y el archivo diario
     (`archiveDailySales` en functions/index.js), para que todo coincida.
   - Los tickets no se borran ni se modifican; es solo un filtro.

## Puntos a cuidar
- Cierres y Liquidación hoy filtran `tickets` por su cuenta (ClosuresPage.tsx, SettlementPage.tsx).
- El archivo diario se genera en una Cloud Function; si no usa el mismo criterio, el archivo no coincidirá.
- Reglas de Firestore hoy son abiertas a cualquier usuario autenticado.
- Orden de inicio: pendiente de decidir por el usuario.
