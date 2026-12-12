-- Загрузить один раз после schema.sql. Все адреса и контакты учебные.
BEGIN;

-- Явно заданные ID из примеров не сдвигают счётчики IDENTITY.
ALTER TABLE realtor ALTER COLUMN realtor_id RESTART WITH 5;
ALTER TABLE tour_operator ALTER COLUMN operator_id RESTART WITH 8;
ALTER TABLE property ALTER COLUMN property_id RESTART WITH 405;
ALTER TABLE room ALTER COLUMN room_id RESTART WITH 7;
ALTER TABLE panorama ALTER COLUMN panorama_id RESTART WITH 17;
ALTER TABLE tour ALTER COLUMN tour_id RESTART WITH 4;
ALTER TABLE scene ALTER COLUMN scene_id RESTART WITH 7;

INSERT INTO realtor (realtor_id, full_name, contact) VALUES
    (4, 'Анна Орлова', 'realtor@example.invalid');

INSERT INTO tour_operator (operator_id, full_name, login) VALUES
    (7, 'Ирина Белова', 'demo_operator');

INSERT INTO property (property_id, realtor_id, address, property_type) VALUES
    (101, 4, 'ул. Примерная, д. 1, кв. 8', 'квартира'),
    (202, 4, 'ул. Примерная, д. 2, кв. 3', 'студия'),
    (303, 4, 'ул. Учебная, д. 7', 'дом'),
    (404, 4, 'ул. Учебная, д. 8', 'дом');

INSERT INTO room (room_id, property_id, name, floor) VALUES
    (1, 101, 'Кухня', 2),
    (2, 101, 'Гостиная', 2),
    (3, 101, 'Спальня', 2),
    (4, 202, 'Кухня', 1),
    (5, 303, 'Кабинет', 1),
    (6, 303, 'Кабинет', 2);

INSERT INTO room_synonym (room_id, name) VALUES
    (1, 'кухонная зона'), (2, 'зал'), (3, 'спальная комната'),
    (5, 'рабочая комната'), (6, 'рабочая комната');

-- 101 повторяет контрольный пример КТ3. Для 202 имя берётся из файла.
-- 303: два одинаковых кандидата и неизвестное название. 404: панорам нет.
INSERT INTO panorama (panorama_id, property_id, file_name, file_uri, room_hint) VALUES
    (11, 101, 'kitchen.jpg', 'panoramas/kitchen.jpg', 'кухня'),
    (12, 101, 'living.jpg', 'panoramas/living.jpg', 'зал'),
    (13, 101, 'bedroom.jpg', 'panoramas/bedroom.jpg', 'спальная комната'),
    (14, 202, 'Кухня.jpg', 'panoramas/202/Кухня.jpg', NULL),
    (15, 303, 'study.jpg', 'panoramas/303/study.jpg', 'кабинет'),
    (16, 303, 'attic.jpg', 'panoramas/303/attic.jpg', 'чердак');

INSERT INTO tour (tour_id, property_id, operator_id, status, created_at) VALUES
    (1, 101, 7, 'published', '2026-11-24 12:00:00+03'),
    (2, 202, 7, 'draft', '2026-12-12 09:00:00+03'),
    (3, 303, 7, 'draft', '2026-12-12 09:05:00+03');

INSERT INTO scene (scene_id, tour_id, room_id, panorama_id, name, order_index, is_start) VALUES
    (1, 1, 1,    11, 'кухня',           1, true),
    (2, 1, 2,    12, 'зал',             2, false),
    (3, 1, 3,    13, 'спальная комната', 3, false),
    (4, 2, 4,    14, 'Кухня.jpg',       1, true),
    (5, 3, NULL, 15, 'кабинет',         1, true),
    (6, 3, NULL, 16, 'чердак',          2, false);

INSERT INTO scene_transition (from_scene_id, to_scene_id, label) VALUES
    (1, 2, 'В гостиную'), (2, 3, 'В спальню');

INSERT INTO tour_version (tour_id, version_number, url, published_at) VALUES
    (1, 1, 'https://example.invalid/tours/1/v/1', '2026-11-24 12:05:00+03');

COMMIT;
