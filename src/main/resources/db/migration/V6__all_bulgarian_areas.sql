-- All 31 multi-member constituencies (МИР) and all 265 municipalities of Bulgaria,
-- so administrators rarely need to add an area by hand.
--
-- Municipality codes are the official ЕКАТТЕ codes from the NSI register
-- (https://www.nsi.bg/nrnm/ekatte/municipalities). Each municipality is put in
-- its МИР; Plovdiv city is МИР 16 and the rest of Plovdiv province МИР 17.
-- Sofia city is really split into МИР 23, 24 and 25 by city district; a
-- municipality here has one МИР, so Столична община is in МИР 23 and МИР 24
-- and 25 have no municipalities yet.
--
-- Earlier demo data used short codes (SOF, PDV, RSE, BGS). They are renamed to
-- the official codes, moving every contest, citizen and session with them; a
-- contest's hash chain doesn't include its area code, so nothing breaks.
-- The demo also had Русе in МИР 18, which is Разград; Русе is МИР 19.

INSERT INTO districts (id, name, kind) VALUES ('BG', 'Република България', 'COUNTRY') ON CONFLICT DO NOTHING;

-- МИР
INSERT INTO districts (id, name, kind)
    SELECT 'MIR01', 'МИР 1 – Благоевград', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 1 – Благоевград' AND id <> 'MIR01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR02', 'МИР 2 – Бургас', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 2 – Бургас' AND id <> 'MIR02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR03', 'МИР 3 – Варна', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 3 – Варна' AND id <> 'MIR03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR04', 'МИР 4 – Велико Търново', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 4 – Велико Търново' AND id <> 'MIR04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR05', 'МИР 5 – Видин', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 5 – Видин' AND id <> 'MIR05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR06', 'МИР 6 – Враца', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 6 – Враца' AND id <> 'MIR06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR07', 'МИР 7 – Габрово', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 7 – Габрово' AND id <> 'MIR07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR08', 'МИР 8 – Добрич', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 8 – Добрич' AND id <> 'MIR08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR09', 'МИР 9 – Кърджали', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 9 – Кърджали' AND id <> 'MIR09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR10', 'МИР 10 – Кюстендил', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 10 – Кюстендил' AND id <> 'MIR10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR11', 'МИР 11 – Ловеч', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 11 – Ловеч' AND id <> 'MIR11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR12', 'МИР 12 – Монтана', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 12 – Монтана' AND id <> 'MIR12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR13', 'МИР 13 – Пазарджик', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 13 – Пазарджик' AND id <> 'MIR13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR14', 'МИР 14 – Перник', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 14 – Перник' AND id <> 'MIR14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR15', 'МИР 15 – Плевен', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 15 – Плевен' AND id <> 'MIR15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR16', 'МИР 16 – Пловдив-град', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 16 – Пловдив-град' AND id <> 'MIR16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR17', 'МИР 17 – Пловдив-област', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 17 – Пловдив-област' AND id <> 'MIR17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR18', 'МИР 18 – Разград', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 18 – Разград' AND id <> 'MIR18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR19', 'МИР 19 – Русе', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 19 – Русе' AND id <> 'MIR19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR20', 'МИР 20 – Силистра', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 20 – Силистра' AND id <> 'MIR20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR21', 'МИР 21 – Сливен', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 21 – Сливен' AND id <> 'MIR21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR22', 'МИР 22 – Смолян', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 22 – Смолян' AND id <> 'MIR22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR23', 'МИР 23 – София', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 23 – София' AND id <> 'MIR23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR24', 'МИР 24 – София', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 24 – София' AND id <> 'MIR24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR25', 'МИР 25 – София', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 25 – София' AND id <> 'MIR25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR26', 'МИР 26 – Софийска', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 26 – Софийска' AND id <> 'MIR26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR27', 'МИР 27 – Стара Загора', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 27 – Стара Загора' AND id <> 'MIR27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR28', 'МИР 28 – Търговище', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 28 – Търговище' AND id <> 'MIR28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR29', 'МИР 29 – Хасково', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 29 – Хасково' AND id <> 'MIR29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR30', 'МИР 30 – Шумен', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 30 – Шумен' AND id <> 'MIR30')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';
INSERT INTO districts (id, name, kind)
    SELECT 'MIR31', 'МИР 31 – Ямбол', 'REGION'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'МИР 31 – Ямбол' AND id <> 'MIR31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'REGION';

-- Old demo codes -> official codes
INSERT INTO districts (id, name, kind)
    SELECT 'SOF46', 'tmp-SOF46', 'MUNICIPALITY' WHERE EXISTS (SELECT 1 FROM districts WHERE id = 'SOF')
    ON CONFLICT DO NOTHING;
UPDATE contests SET district_id = 'SOF46' WHERE district_id = 'SOF';
UPDATE citizens SET district_id = 'SOF46' WHERE district_id = 'SOF';
UPDATE sessions SET district_id = 'SOF46' WHERE district_id = 'SOF';
DELETE FROM districts WHERE id = 'SOF';
INSERT INTO districts (id, name, kind)
    SELECT 'PDV22', 'tmp-PDV22', 'MUNICIPALITY' WHERE EXISTS (SELECT 1 FROM districts WHERE id = 'PDV')
    ON CONFLICT DO NOTHING;
UPDATE contests SET district_id = 'PDV22' WHERE district_id = 'PDV';
UPDATE citizens SET district_id = 'PDV22' WHERE district_id = 'PDV';
UPDATE sessions SET district_id = 'PDV22' WHERE district_id = 'PDV';
DELETE FROM districts WHERE id = 'PDV';
INSERT INTO districts (id, name, kind)
    SELECT 'RSE27', 'tmp-RSE27', 'MUNICIPALITY' WHERE EXISTS (SELECT 1 FROM districts WHERE id = 'RSE')
    ON CONFLICT DO NOTHING;
UPDATE contests SET district_id = 'RSE27' WHERE district_id = 'RSE';
UPDATE citizens SET district_id = 'RSE27' WHERE district_id = 'RSE';
UPDATE sessions SET district_id = 'RSE27' WHERE district_id = 'RSE';
DELETE FROM districts WHERE id = 'RSE';
INSERT INTO districts (id, name, kind)
    SELECT 'BGS04', 'tmp-BGS04', 'MUNICIPALITY' WHERE EXISTS (SELECT 1 FROM districts WHERE id = 'BGS')
    ON CONFLICT DO NOTHING;
UPDATE contests SET district_id = 'BGS04' WHERE district_id = 'BGS';
UPDATE citizens SET district_id = 'BGS04' WHERE district_id = 'BGS';
UPDATE sessions SET district_id = 'BGS04' WHERE district_id = 'BGS';
DELETE FROM districts WHERE id = 'BGS';

-- Municipalities (a name that already exists under another code is kept as it is)
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG01', 'Община Банско', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Банско' AND id <> 'BLG01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG02', 'Община Белица', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Белица' AND id <> 'BLG02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG03', 'Община Благоевград', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Благоевград' AND id <> 'BLG03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG11', 'Община Гоце Делчев', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Гоце Делчев' AND id <> 'BLG11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG13', 'Община Гърмен', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Гърмен' AND id <> 'BLG13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG28', 'Община Кресна', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кресна' AND id <> 'BLG28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG33', 'Община Петрич', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Петрич' AND id <> 'BLG33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG37', 'Община Разлог', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Разлог' AND id <> 'BLG37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG40', 'Община Сандански', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сандански' AND id <> 'BLG40')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG42', 'Община Сатовча', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сатовча' AND id <> 'BLG42')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG44', 'Община Симитли', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Симитли' AND id <> 'BLG44')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG49', 'Община Струмяни', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Струмяни' AND id <> 'BLG49')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG52', 'Община Хаджидимово', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Хаджидимово' AND id <> 'BLG52')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BLG53', 'Община Якоруда', 'MUNICIPALITY', 'MIR01'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Якоруда' AND id <> 'BLG53')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS01', 'Община Айтос', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Айтос' AND id <> 'BGS01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS04', 'Община Бургас', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бургас' AND id <> 'BGS04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS06', 'Община Средец', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Средец' AND id <> 'BGS06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS08', 'Община Камено', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Камено' AND id <> 'BGS08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS09', 'Община Карнобат', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Карнобат' AND id <> 'BGS09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS12', 'Община Малко Търново', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Малко Търново' AND id <> 'BGS12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS13', 'Община Царево', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Царево' AND id <> 'BGS13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS15', 'Община Несебър', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Несебър' AND id <> 'BGS15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS17', 'Община Поморие', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Поморие' AND id <> 'BGS17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS18', 'Община Руен', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Руен' AND id <> 'BGS18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS21', 'Община Созопол', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Созопол' AND id <> 'BGS21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS23', 'Община Сунгурларе', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сунгурларе' AND id <> 'BGS23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'BGS27', 'Община Приморско', 'MUNICIPALITY', 'MIR02'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Приморско' AND id <> 'BGS27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR01', 'Община Аврен', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Аврен' AND id <> 'VAR01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR02', 'Община Аксаково', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Аксаково' AND id <> 'VAR02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR04', 'Община Белослав', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Белослав' AND id <> 'VAR04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR05', 'Община Бяла (обл. Варна)', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бяла (обл. Варна)' AND id <> 'VAR05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR06', 'Община Варна', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Варна' AND id <> 'VAR06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR08', 'Община Ветрино', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ветрино' AND id <> 'VAR08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR09', 'Община Вълчи дол', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Вълчи дол' AND id <> 'VAR09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR13', 'Община Долни чифлик', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Долни чифлик' AND id <> 'VAR13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR14', 'Община Девня', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Девня' AND id <> 'VAR14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR16', 'Община Дългопол', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Дългопол' AND id <> 'VAR16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR24', 'Община Провадия', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Провадия' AND id <> 'VAR24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VAR26', 'Община Суворово', 'MUNICIPALITY', 'MIR03'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Суворово' AND id <> 'VAR26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR04', 'Община Велико Търново', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Велико Търново' AND id <> 'VTR04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR06', 'Община Горна Оряховица', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Горна Оряховица' AND id <> 'VTR06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR13', 'Община Елена', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Елена' AND id <> 'VTR13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR14', 'Община Златарица', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Златарица' AND id <> 'VTR14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR20', 'Община Лясковец', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Лясковец' AND id <> 'VTR20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR22', 'Община Павликени', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Павликени' AND id <> 'VTR22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR26', 'Община Полски Тръмбеш', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Полски Тръмбеш' AND id <> 'VTR26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR28', 'Община Свищов', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Свищов' AND id <> 'VTR28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR31', 'Община Стражица', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Стражица' AND id <> 'VTR31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VTR32', 'Община Сухиндол', 'MUNICIPALITY', 'MIR04'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сухиндол' AND id <> 'VTR32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID01', 'Община Белоградчик', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Белоградчик' AND id <> 'VID01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID03', 'Община Бойница', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бойница' AND id <> 'VID03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID06', 'Община Брегово', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Брегово' AND id <> 'VID06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID09', 'Община Видин', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Видин' AND id <> 'VID09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID15', 'Община Грамада', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Грамада' AND id <> 'VID15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID16', 'Община Димово', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Димово' AND id <> 'VID16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID22', 'Община Кула', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кула' AND id <> 'VID22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID25', 'Община Макреш', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Макреш' AND id <> 'VID25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID30', 'Община Ново село', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ново село' AND id <> 'VID30')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID33', 'Община Ружинци', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ружинци' AND id <> 'VID33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VID37', 'Община Чупрене', 'MUNICIPALITY', 'MIR05'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Чупрене' AND id <> 'VID37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC05', 'Община Борован', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Борован' AND id <> 'VRC05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC08', 'Община Бяла Слатина', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бяла Слатина' AND id <> 'VRC08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC10', 'Община Враца', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Враца' AND id <> 'VRC10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC20', 'Община Козлодуй', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Козлодуй' AND id <> 'VRC20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC21', 'Община Криводол', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Криводол' AND id <> 'VRC21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC27', 'Община Мездра', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Мездра' AND id <> 'VRC27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC28', 'Община Мизия', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Мизия' AND id <> 'VRC28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC31', 'Община Оряхово', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Оряхово' AND id <> 'VRC31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC32', 'Община Роман', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Роман' AND id <> 'VRC32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'VRC35', 'Община Хайредин', 'MUNICIPALITY', 'MIR06'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Хайредин' AND id <> 'VRC35')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'GAB05', 'Община Габрово', 'MUNICIPALITY', 'MIR07'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Габрово' AND id <> 'GAB05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'GAB12', 'Община Дряново', 'MUNICIPALITY', 'MIR07'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Дряново' AND id <> 'GAB12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'GAB29', 'Община Севлиево', 'MUNICIPALITY', 'MIR07'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Севлиево' AND id <> 'GAB29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'GAB35', 'Община Трявна', 'MUNICIPALITY', 'MIR07'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Трявна' AND id <> 'GAB35')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB03', 'Община Балчик', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Балчик' AND id <> 'DOB03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB12', 'Община Генерал Тошево', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Генерал Тошево' AND id <> 'DOB12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB15', 'Община Добричка', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Добричка' AND id <> 'DOB15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB17', 'Община Каварна', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Каварна' AND id <> 'DOB17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB20', 'Община Крушари', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Крушари' AND id <> 'DOB20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB27', 'Община Тервел', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Тервел' AND id <> 'DOB27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB28', 'Община Добрич', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Добрич' AND id <> 'DOB28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'DOB29', 'Община Шабла', 'MUNICIPALITY', 'MIR08'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Шабла' AND id <> 'DOB29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ02', 'Община Ардино', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ардино' AND id <> 'KRZ02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ08', 'Община Джебел', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Джебел' AND id <> 'KRZ08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ14', 'Община Кирково', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кирково' AND id <> 'KRZ14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ15', 'Община Крумовград', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Крумовград' AND id <> 'KRZ15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ16', 'Община Кърджали', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кърджали' AND id <> 'KRZ16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ21', 'Община Момчилград', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Момчилград' AND id <> 'KRZ21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KRZ35', 'Община Черноочене', 'MUNICIPALITY', 'MIR09'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Черноочене' AND id <> 'KRZ35')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL04', 'Община Бобов дол', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бобов дол' AND id <> 'KNL04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL05', 'Община Бобошево', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бобошево' AND id <> 'KNL05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL27', 'Община Кочериново', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кочериново' AND id <> 'KNL27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL29', 'Община Кюстендил', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кюстендил' AND id <> 'KNL29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL31', 'Община Невестино', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Невестино' AND id <> 'KNL31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL38', 'Община Рила', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Рила' AND id <> 'KNL38')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL41', 'Община Сапарева баня', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сапарева баня' AND id <> 'KNL41')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL48', 'Община Дупница', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Дупница' AND id <> 'KNL48')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'KNL50', 'Община Трекляно', 'MUNICIPALITY', 'MIR10'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Трекляно' AND id <> 'KNL50')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV02', 'Община Априлци', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Априлци' AND id <> 'LOV02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV17', 'Община Летница', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Летница' AND id <> 'LOV17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV18', 'Община Ловеч', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ловеч' AND id <> 'LOV18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV19', 'Община Луковит', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Луковит' AND id <> 'LOV19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV33', 'Община Тетевен', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Тетевен' AND id <> 'LOV33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV34', 'Община Троян', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Троян' AND id <> 'LOV34')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV36', 'Община Угърчин', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Угърчин' AND id <> 'LOV36')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'LOV38', 'Община Ябланица', 'MUNICIPALITY', 'MIR11'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ябланица' AND id <> 'LOV38')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON02', 'Община Берковица', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Берковица' AND id <> 'MON02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON04', 'Община Бойчиновци', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бойчиновци' AND id <> 'MON04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON07', 'Община Брусарци', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Брусарци' AND id <> 'MON07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON11', 'Община Вълчедръм', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Вълчедръм' AND id <> 'MON11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON12', 'Община Вършец', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Вършец' AND id <> 'MON12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON14', 'Община Георги Дамяново', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Георги Дамяново' AND id <> 'MON14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON24', 'Община Лом', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Лом' AND id <> 'MON24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON26', 'Община Медковец', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Медковец' AND id <> 'MON26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON29', 'Община Монтана', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Монтана' AND id <> 'MON29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON36', 'Община Чипровци', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Чипровци' AND id <> 'MON36')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'MON38', 'Община Якимово', 'MUNICIPALITY', 'MIR12'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Якимово' AND id <> 'MON38')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ03', 'Община Батак', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Батак' AND id <> 'PAZ03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ04', 'Община Белово', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Белово' AND id <> 'PAZ04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ06', 'Община Брацигово', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Брацигово' AND id <> 'PAZ06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ08', 'Община Велинград', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Велинград' AND id <> 'PAZ08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ14', 'Община Лесичово', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Лесичово' AND id <> 'PAZ14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ19', 'Община Пазарджик', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Пазарджик' AND id <> 'PAZ19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ20', 'Община Панагюрище', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Панагюрище' AND id <> 'PAZ20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ21', 'Община Пещера', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Пещера' AND id <> 'PAZ21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ24', 'Община Ракитово', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ракитово' AND id <> 'PAZ24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ29', 'Община Септември', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Септември' AND id <> 'PAZ29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ32', 'Община Стрелча', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Стрелча' AND id <> 'PAZ32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PAZ39', 'Община Сърница', 'MUNICIPALITY', 'MIR13'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сърница' AND id <> 'PAZ39')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER08', 'Община Брезник', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Брезник' AND id <> 'PER08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER19', 'Община Земен', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Земен' AND id <> 'PER19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER22', 'Община Ковачевци', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ковачевци' AND id <> 'PER22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER32', 'Община Перник', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Перник' AND id <> 'PER32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER36', 'Община Радомир', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Радомир' AND id <> 'PER36')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PER51', 'Община Трън', 'MUNICIPALITY', 'MIR14'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Трън' AND id <> 'PER51')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN03', 'Община Белене', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Белене' AND id <> 'PVN03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN08', 'Община Гулянци', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Гулянци' AND id <> 'PVN08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN10', 'Община Долна Митрополия', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Долна Митрополия' AND id <> 'PVN10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN11', 'Община Долни Дъбник', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Долни Дъбник' AND id <> 'PVN11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN16', 'Община Левски', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Левски' AND id <> 'PVN16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN21', 'Община Никопол', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Никопол' AND id <> 'PVN21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN23', 'Община Искър', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Искър' AND id <> 'PVN23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN24', 'Община Плевен', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Плевен' AND id <> 'PVN24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN27', 'Община Пордим', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Пордим' AND id <> 'PVN27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN37', 'Община Червен бряг', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Червен бряг' AND id <> 'PVN37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PVN39', 'Община Кнежа', 'MUNICIPALITY', 'MIR15'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кнежа' AND id <> 'PVN39')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV01', 'Община Асеновград', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Асеновград' AND id <> 'PDV01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV07', 'Община Брезово', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Брезово' AND id <> 'PDV07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV12', 'Община Калояново', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Калояново' AND id <> 'PDV12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV13', 'Община Карлово', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Карлово' AND id <> 'PDV13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV15', 'Община Лъки', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Лъки' AND id <> 'PDV15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV17', 'Община Марица', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Марица' AND id <> 'PDV17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV22', 'Община Пловдив', 'MUNICIPALITY', 'MIR16'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Пловдив' AND id <> 'PDV22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV23', 'Община Първомай', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Първомай' AND id <> 'PDV23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV25', 'Община Раковски', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Раковски' AND id <> 'PDV25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV26', 'Община Родопи', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Родопи' AND id <> 'PDV26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV28', 'Община Садово', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Садово' AND id <> 'PDV28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV33', 'Община Съединение', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Съединение' AND id <> 'PDV33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV37', 'Община Хисаря', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Хисаря' AND id <> 'PDV37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV39', 'Община Кричим', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кричим' AND id <> 'PDV39')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV40', 'Община Перушица', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Перушица' AND id <> 'PDV40')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV41', 'Община Стамболийски', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Стамболийски' AND id <> 'PDV41')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV42', 'Община Куклен', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Куклен' AND id <> 'PDV42')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'PDV43', 'Община Сопот', 'MUNICIPALITY', 'MIR17'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сопот' AND id <> 'PDV43')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ11', 'Община Завет', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Завет' AND id <> 'RAZ11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ14', 'Община Исперих', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Исперих' AND id <> 'RAZ14')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ16', 'Община Кубрат', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кубрат' AND id <> 'RAZ16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ17', 'Община Лозница', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Лозница' AND id <> 'RAZ17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ26', 'Община Разград', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Разград' AND id <> 'RAZ26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ29', 'Община Самуил', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Самуил' AND id <> 'RAZ29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RAZ36', 'Община Цар Калоян', 'MUNICIPALITY', 'MIR18'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Цар Калоян' AND id <> 'RAZ36')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE03', 'Община Борово', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Борово' AND id <> 'RSE03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE04', 'Община Бяла (обл. Русе)', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Бяла (обл. Русе)' AND id <> 'RSE04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE05', 'Община Ветово', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ветово' AND id <> 'RSE05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE08', 'Община Две могили', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Две могили' AND id <> 'RSE08')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE13', 'Община Иваново', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Иваново' AND id <> 'RSE13')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE27', 'Община Русе', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Русе' AND id <> 'RSE27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE33', 'Община Сливо поле', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сливо поле' AND id <> 'RSE33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'RSE37', 'Община Ценово', 'MUNICIPALITY', 'MIR19'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ценово' AND id <> 'RSE37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS01', 'Община Алфатар', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Алфатар' AND id <> 'SLS01')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS07', 'Община Главиница', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Главиница' AND id <> 'SLS07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS10', 'Община Дулово', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Дулово' AND id <> 'SLS10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS15', 'Община Кайнарджа', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Кайнарджа' AND id <> 'SLS15')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS31', 'Община Силистра', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Силистра' AND id <> 'SLS31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS32', 'Община Ситово', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ситово' AND id <> 'SLS32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLS34', 'Община Тутракан', 'MUNICIPALITY', 'MIR20'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Тутракан' AND id <> 'SLS34')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLV11', 'Община Котел', 'MUNICIPALITY', 'MIR21'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Котел' AND id <> 'SLV11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLV16', 'Община Нова Загора', 'MUNICIPALITY', 'MIR21'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Нова Загора' AND id <> 'SLV16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLV20', 'Община Сливен', 'MUNICIPALITY', 'MIR21'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сливен' AND id <> 'SLV20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SLV24', 'Община Твърдица', 'MUNICIPALITY', 'MIR21'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Твърдица' AND id <> 'SLV24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML02', 'Община Баните', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Баните' AND id <> 'SML02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML05', 'Община Борино', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Борино' AND id <> 'SML05')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML09', 'Община Девин', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Девин' AND id <> 'SML09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML10', 'Община Доспат', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Доспат' AND id <> 'SML10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML11', 'Община Златоград', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Златоград' AND id <> 'SML11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML16', 'Община Мадан', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Мадан' AND id <> 'SML16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML18', 'Община Неделино', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Неделино' AND id <> 'SML18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML27', 'Община Рудозем', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Рудозем' AND id <> 'SML27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML31', 'Община Смолян', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Смолян' AND id <> 'SML31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SML38', 'Община Чепеларе', 'MUNICIPALITY', 'MIR22'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Чепеларе' AND id <> 'SML38')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO06', 'Община Божурище', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Божурище' AND id <> 'SFO06')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO07', 'Община Ботевград', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ботевград' AND id <> 'SFO07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO09', 'Община Годеч', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Годеч' AND id <> 'SFO09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO10', 'Община Горна Малина', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Горна Малина' AND id <> 'SFO10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO16', 'Община Драгоман', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Драгоман' AND id <> 'SFO16')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO17', 'Община Елин Пелин', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Елин Пелин' AND id <> 'SFO17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO18', 'Община Етрополе', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Етрополе' AND id <> 'SFO18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO20', 'Община Ихтиман', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ихтиман' AND id <> 'SFO20')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO24', 'Община Копривщица', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Копривщица' AND id <> 'SFO24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO25', 'Община Костенец', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Костенец' AND id <> 'SFO25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO26', 'Община Костинброд', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Костинброд' AND id <> 'SFO26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO34', 'Община Правец', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Правец' AND id <> 'SFO34')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO39', 'Община Самоков', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Самоков' AND id <> 'SFO39')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO43', 'Община Своге', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Своге' AND id <> 'SFO43')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO45', 'Община Сливница', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Сливница' AND id <> 'SFO45')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO47', 'Община Златица', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Златица' AND id <> 'SFO47')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO54', 'Община Антон', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Антон' AND id <> 'SFO54')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO55', 'Община Пирдоп', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Пирдоп' AND id <> 'SFO55')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO56', 'Община Мирково', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Мирково' AND id <> 'SFO56')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO57', 'Община Чавдар', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Чавдар' AND id <> 'SFO57')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO58', 'Община Челопеч', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Челопеч' AND id <> 'SFO58')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SFO59', 'Община Долна баня', 'MUNICIPALITY', 'MIR26'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Долна баня' AND id <> 'SFO59')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SOF46', 'Столична община', 'MUNICIPALITY', 'MIR23'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Столична община' AND id <> 'SOF46')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR04', 'Община Братя Даскалови', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Братя Даскалови' AND id <> 'SZR04')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR07', 'Община Гълъбово', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Гълъбово' AND id <> 'SZR07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR12', 'Община Казанлък', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Казанлък' AND id <> 'SZR12')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR22', 'Община Мъглиж', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Мъглиж' AND id <> 'SZR22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR23', 'Община Опан', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Опан' AND id <> 'SZR23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR24', 'Община Павел баня', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Павел баня' AND id <> 'SZR24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR27', 'Община Раднево', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Раднево' AND id <> 'SZR27')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR31', 'Община Стара Загора', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Стара Загора' AND id <> 'SZR31')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR36', 'Община Чирпан', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Чирпан' AND id <> 'SZR36')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR37', 'Община Гурково', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Гурково' AND id <> 'SZR37')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SZR38', 'Община Николаево', 'MUNICIPALITY', 'MIR27'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Николаево' AND id <> 'SZR38')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'TGV02', 'Община Антоново', 'MUNICIPALITY', 'MIR28'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Антоново' AND id <> 'TGV02')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'TGV22', 'Община Омуртаг', 'MUNICIPALITY', 'MIR28'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Омуртаг' AND id <> 'TGV22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'TGV23', 'Община Опака', 'MUNICIPALITY', 'MIR28'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Опака' AND id <> 'TGV23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'TGV24', 'Община Попово', 'MUNICIPALITY', 'MIR28'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Попово' AND id <> 'TGV24')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'TGV35', 'Община Търговище', 'MUNICIPALITY', 'MIR28'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Търговище' AND id <> 'TGV35')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV09', 'Община Димитровград', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Димитровград' AND id <> 'HKV09')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV11', 'Община Ивайловград', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ивайловград' AND id <> 'HKV11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV17', 'Община Любимец', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Любимец' AND id <> 'HKV17')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV18', 'Община Маджарово', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Маджарово' AND id <> 'HKV18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV19', 'Община Минерални бани', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Минерални бани' AND id <> 'HKV19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV28', 'Община Свиленград', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Свиленград' AND id <> 'HKV28')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV29', 'Община Симеоновград', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Симеоновград' AND id <> 'HKV29')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV30', 'Община Стамболово', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Стамболово' AND id <> 'HKV30')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV32', 'Община Тополовград', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Тополовград' AND id <> 'HKV32')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV33', 'Община Харманли', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Харманли' AND id <> 'HKV33')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'HKV34', 'Община Хасково', 'MUNICIPALITY', 'MIR29'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Хасково' AND id <> 'HKV34')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU07', 'Община Венец', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Венец' AND id <> 'SHU07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU10', 'Община Върбица', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Върбица' AND id <> 'SHU10')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU11', 'Община Хитрино', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Хитрино' AND id <> 'SHU11')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU18', 'Община Каолиново', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Каолиново' AND id <> 'SHU18')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU19', 'Община Каспичан', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Каспичан' AND id <> 'SHU19')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU21', 'Община Никола Козлево', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Никола Козлево' AND id <> 'SHU21')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU22', 'Община Нови пазар', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Нови пазар' AND id <> 'SHU22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU23', 'Община Велики Преслав', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Велики Преслав' AND id <> 'SHU23')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU25', 'Община Смядово', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Смядово' AND id <> 'SHU25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'SHU30', 'Община Шумен', 'MUNICIPALITY', 'MIR30'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Шумен' AND id <> 'SHU30')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'JAM03', 'Община Болярово', 'MUNICIPALITY', 'MIR31'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Болярово' AND id <> 'JAM03')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'JAM07', 'Община Елхово', 'MUNICIPALITY', 'MIR31'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Елхово' AND id <> 'JAM07')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'JAM22', 'Община Страджа', 'MUNICIPALITY', 'MIR31'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Страджа' AND id <> 'JAM22')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'JAM25', 'Община Тунджа', 'MUNICIPALITY', 'MIR31'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Тунджа' AND id <> 'JAM25')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
INSERT INTO districts (id, name, kind, parent_id)
    SELECT 'JAM26', 'Община Ямбол', 'MUNICIPALITY', 'MIR31'
    WHERE NOT EXISTS (SELECT 1 FROM districts WHERE name = 'Община Ямбол' AND id <> 'JAM26')
    ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, kind = 'MUNICIPALITY', parent_id = EXCLUDED.parent_id;
