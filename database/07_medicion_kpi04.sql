-- Consulta de lectura. Ajustar desde y hasta al periodo que se desea evaluar.
-- Usa el último control registrado por Administrador/Coordinador para cada orden.
-- Una orden sin control no se interpreta como ausencia de retraso.
WITH periodo AS (
    SELECT DATE '2026-11-23' AS desde, DATE '2026-11-29' AS hasta
), controles AS (
    SELECT id_orden, tipo_evento,
           ROW_NUMBER() OVER (
               PARTITION BY id_orden ORDER BY fecha_hora DESC, id_historial DESC
           ) AS posicion
    FROM public.historial_orden
    WHERE tipo_evento IN (
        'CONTROL_DISPOSITIVOS_SIN_RETRASO', 'RETRASO_FALTA_DISPOSITIVOS'
    )
), muestra AS (
    SELECT o.id_orden, c.tipo_evento
    FROM public.orden_trabajo o
    CROSS JOIN periodo p
    LEFT JOIN controles c ON c.id_orden = o.id_orden AND c.posicion = 1
    WHERE o.estado = 'FINALIZADA'
      AND o.fecha_finalizacion >= p.desde
      AND o.fecha_finalizacion < p.hasta + INTERVAL '1 day'
), resumen AS (
    SELECT COUNT(*) AS ordenes_finalizadas,
           COUNT(*) FILTER (WHERE tipo_evento = 'CONTROL_DISPOSITIVOS_SIN_RETRASO') AS sin_retraso_dispositivos,
           COUNT(*) FILTER (WHERE tipo_evento = 'RETRASO_FALTA_DISPOSITIVOS') AS con_retraso_dispositivos,
           COUNT(*) FILTER (WHERE tipo_evento IS NULL) AS sin_clasificar
    FROM muestra
)
SELECT p.desde, p.hasta, r.*,
       CASE WHEN ordenes_finalizadas > 0 AND sin_clasificar = 0
            THEN ROUND(100.0 * sin_retraso_dispositivos / ordenes_finalizadas, 2)
            ELSE NULL END AS kpi04_porcentaje,
       CASE WHEN ordenes_finalizadas = 0 THEN 'SIN_DATOS'
            WHEN sin_clasificar > 0 THEN 'INCOMPLETO'
            ELSE 'CALCULADO' END AS estado_medicion
FROM resumen r CROSS JOIN periodo p;
