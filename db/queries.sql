-- Только чтение. Результаты в комментариях относятся к исходным данным seed.sql.

-- 1. Объекты и число панорам, включая пустой комплект 404 (3, 1, 2, 0).
SELECT p.property_id, p.address, r.full_name, count(a.panorama_id) AS panoramas
FROM property p
JOIN realtor r USING (realtor_id)
LEFT JOIN panorama a USING (property_id)
GROUP BY p.property_id, r.realtor_id
ORDER BY p.property_id;

-- 2. Названия и синонимы для подбора. У объекта 303 два кабинета на разных этажах.
SELECT r.property_id, r.room_id, r.name, r.floor,
       string_agg(s.name, ', ' ORDER BY s.name) AS synonyms
FROM room r LEFT JOIN room_synonym s USING (room_id)
GROUP BY r.room_id
ORDER BY r.property_id, r.room_id;

-- 3. Сцены по порядку. У сцен 5 и 6 помещение ещё не выбрано.
SELECT s.tour_id, s.order_index, s.scene_id, s.is_start, p.file_name, p.room_hint,
       s.room_id, r.name AS room_name
FROM scene s
JOIN panorama p USING (panorama_id)
LEFT JOIN room r USING (room_id)
ORDER BY s.tour_id, s.order_index;

-- 4. Исходная и конечная сцены. На старте есть только 1 → 2 и 2 → 3.
SELECT a.tour_id, e.from_scene_id, e.to_scene_id, e.label
FROM scene_transition e JOIN scene a ON a.scene_id = e.from_scene_id
ORDER BY a.tour_id, e.transition_id;

-- 5. Независимая сверка с обходом графа в Java. UNION останавливает обход цикла.
-- Для тура 3 недостижима сцена 6. Пустой тур или тур без старта тоже попадёт в выборку.
WITH RECURSIVE reachable AS (
    SELECT tour_id, scene_id FROM scene WHERE is_start
    UNION
    SELECT r.tour_id, e.to_scene_id
    FROM reachable r JOIN scene_transition e ON e.from_scene_id = r.scene_id
)
SELECT t.tour_id, count(s.scene_id) AS total, count(r.scene_id) AS reached,
       array_agg(s.scene_id ORDER BY s.scene_id)
           FILTER (WHERE s.scene_id IS NOT NULL AND r.scene_id IS NULL) AS unreachable
FROM tour t
LEFT JOIN scene s USING (tour_id)
LEFT JOIN reachable r ON r.tour_id = t.tour_id AND r.scene_id = s.scene_id
GROUP BY t.tour_id
HAVING count(s.scene_id) = 0 OR count(s.scene_id) <> count(r.scene_id)
ORDER BY t.tour_id;

-- 6. Журнал публикаций. Сначала версия 1 есть только у тура 1.
SELECT t.tour_id, t.property_id, o.login, t.status, v.version_number, v.url, v.published_at
FROM tour t
JOIN tour_operator o USING (operator_id)
LEFT JOIN tour_version v USING (tour_id)
ORDER BY t.tour_id, v.version_number;
