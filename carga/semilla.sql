-- Datos inventados para medir con volumen (aprox. un año de uso). Solo para la base de carga.
create extension if not exists pgcrypto;

insert into usuarios(nombre, email, password_hash, rol)
select 'Productor '||g, 'productor'||g||'@carga.test', clave, 'AGRICULTOR'
from generate_series(1,300) g, (select crypt('Carga12345', gen_salt('bf',10)) clave) c
union all
select 'Agrónomo '||g, 'agronomo'||g||'@carga.test', clave, 'EXPERTO'
from generate_series(1,30) g, (select crypt('Carga12345', gen_salt('bf',10)) clave) c;

insert into fincas(usuario_id, nombre, departamento, municipio)
select u.id, 'Finca '||g||' de '||u.nombre, 'Norte de Santander', 'Ocaña'
from usuarios u, generate_series(1,2) g where u.rol = 'AGRICULTOR';

-- Cada agrónomo atiende unas 20 fincas
insert into agronomo_fincas(agronomo_id, finca_id)
select a.id, f.id
from (select id, row_number() over (order by email) - 1 n from usuarios where rol = 'EXPERTO') a
join (select id, row_number() over (order by id) n from fincas) f on f.n % 30 = a.n;

insert into lotes(finca_id, nombre, geometria, area_hectareas, perimetro_metros)
select f.id, 'Lote '||g, ST_Buffer(ST_SetSRID(ST_MakePoint(-73.3 + random()*0.2, 8.2 + random()*0.2), 4326), 0.0008, 12), 2.1, 520
from fincas f, generate_series(1,4) g;

insert into detecciones_georeferenciadas(lote_id, usuario_id, enfermedad, porcentaje_confianza, ubicacion)
select l.id, f.usuario_id, 'Moniliasis', 90, ST_Centroid(l.geometria)
from lotes l join fincas f on f.id = l.finca_id, generate_series(1,3);

insert into diagnosticos(usuario_id, imagen_url, nombre_enfermedad, nombre_cientifico, codigo_clase, severidad, confianza, probabilidad, tiene_enfermedad, concluyente, recomendaciones_json, created_at)
select u.id, '', case when g % 3 = 0 then 'Moniliasis — Etapa avanzada' else 'Mazorca Sana' end, 'M. roreri',
       case when g % 3 = 0 then 'monilia_m3' else 'healthy' end, case when g % 3 = 0 then 'Alta' else 'Nula' end,
       '90%', 0.9, g % 3 = 0, true, '[]', now() - g * interval '3 days' - random() * interval '1 day'
from usuarios u, generate_series(1,100) g where u.rol = 'AGRICULTOR';

insert into ventas_cacao(usuario_id, cantidad, unidad, tipo_grano, humedad, total_estimado, fecha)
select u.id, g, 'Kg', 'Seco Fermentado', '7%', g * 8000, now() - g * interval '5 days'
from usuarios u, generate_series(1,60) g where u.rol = 'AGRICULTOR';

insert into notificaciones(usuario_id, tipo, titulo, mensaje, leida, created_at)
select u.id, 'VISITA_PROGRAMADA', 'Visita programada', 'Tu agrónomo programó una visita.', g > 3, now() - g * interval '4 days'
from usuarios u, generate_series(1,50) g;

insert into visitas_tecnicas(agronomo_id, agricultor_id, finca_id, estado, fecha_programada, motivo)
select af.agronomo_id, f.usuario_id, f.id, case when g <= 2 then 'PROGRAMADA' else 'COMPLETADA' end,
       now() + (2 - g) * interval '20 days' + random() * interval '10 days', 'Seguimiento de sanidad'
from agronomo_fincas af join fincas f on f.id = af.finca_id, generate_series(1,8) g;

analyze;
