package ru.sergst.anthill.config;

import lombok.experimental.UtilityClass;

import java.awt.*;

import static java.awt.Color.*;

@UtilityClass
public final class Constants {
    /**
     * Action delay ms
     */
    public static int DELAY = 10;

    public static int MAX_ANT_COUNT = 20;

    public static final int WORLD_WIDTH = 400;
    public static final int WORLD_HEIGHT = 400;

    public static final Color BACKGROUND_COLOR = WHITE;
    public static final Color ANT_COLOR = BLACK;
    public static final Color ANT_WITH_FOOD_COLOR = GREEN;
    public static final Color ANT_HOME_COLOR = RED;

    public static final int ENTITY_WIDTH = 5;
    public static final int ENTITY_HEIGHT = 5;

    public static final Dimension ENTITY_DIMENSION = new Dimension(ENTITY_WIDTH, ENTITY_HEIGHT);

    public static final int FOODS_PER_ANT_MULTIPLIER = 5;
    public static final int FOOD_POINTS_COUNT = 5;

    public static final int MARK_WEIGHT = 255;
    public static final int MAX_MARK_WEIGHT = MARK_WEIGHT * MAX_ANT_COUNT;

    /** Полураспад феромона, секунд: испарение привязано к реальному времени, а не к тику.
     *  Короткое (8с): пока еда есть — тропа непрерывно подкрепляется возвращающимися муравьями и живёт;
     *  после исчерпания еды подкрепление прекращается и тропа рассасывается за ~полминуты, не собирая муравьёв впустую. */
    public static final double PHEROMONE_HALF_LIFE_SECONDS = 8.0;

    /** Радиус восприятия феромона и шаг муравья, клеток мира (кольца вокруг текущей). */
    public static final int SMELL_RADIUS_CELLS = 2;

    /** Затухание запаха феромона по дистанции (px): сильный след (возвращающиеся, ~5100 при капе) чуется с ~16px, выдохшийся (255) почти вплотную — «чем сильнее след, тем дальше чуешь». */
    public static final double SMELL_DECAY_PX = 16.0;

    /** Тропа: полная сила (+буст наружу +3 + фильтр «не пятиться») в радиусе 140px от дома; 140-260px — умеренная log1p/3 + дальний буст +1 (дальняя линия по следу, не колонна); за 260px тропа не гонит. */
    public static final int TRAIL_NEAR_HOME_PX = 140;
    public static final int TRAIL_FAR_PX = 260;

    /** Делитель силы тропы за TRAIL_NEAR_HOME_PX: умеренная тропа log1p/3 (~2-3) — дальняя линия по следу, не колонна (вблизи дома делитель 1 — полная). */
    public static final int TRAIL_FAR_DIV = 3;

    /** Присутствие у норки (off-trail/off-food бродяги 30-90px тянутся к дому +3 слабо — победа только при повороте; тропа/еда перевешивают — колонна и сбор не тронуты; полоса 30-90, не 30-150: 150 оседало дрейфом в дугу 120-170 «кучка у норки»; d<30 свободно, d>90 свободно). */
    public static final int HOME_PULL_MIN_PX = 30;
    public static final int HOME_PULL_MAX_PX = 90;

    /** Градиент к дому — только сеть крайнего дрейфа: d>300 +2 (d>240 +3 собирал облако 90-180 у норки «кучка ближе к норке»; «не убегают вдаль» держат тропа-140/стена-60/угол-60/spacing-26/дрейф-260 off-trail, не градиент). */
    public static final int HOME_PULL_EXTREME_PX = 300;
    public static final int HOME_PULL_EXTREME_W = 2;

    /** Дренаж обхода разведчика к дому: предпочтение ближе-к-дому только при d>120px (при d≤120 обход случаен — не пакует кольцо у норки). */
    public static final int DETOUR_HOME_DRAIN_PX = 120;

    /** Стены: +2 в полосе ≤60px (90 оставляло зону 60-100px у дальней стены пустой — жили полосой 100-270); выключено при еде в 90px (кучи в полосе 60-90 у краёв собираются). */
    public static final int WALL_BAND_PX = 60;
    public static final int WALL_FOOD_DISABLE_PX = 90;

    /** Угол: отползание ≤60px от угла/края (20px оставляло зону 20-120px местом зависания стаи в дальних углах — «2 дальних угла собираются»), выключено при еде в 60px (угловые кучи собираются). */
    public static final int CORNER_FLEE_PX = 60;
    public static final int CORNER_FOOD_DISABLE_PX = 60;

    /** Лёгкое личное пространство: +3 за клетку в 26px без соседей (без него стая запрессовывается у дальней стены: d≈451-484, 14 доставок — проверено; «не кучковаться», не «от норки»). */
    public static final int SPACING_PX = 26;
    public static final int SPACING_BONUS_W = 3;

    /** Притяжение к еде: ближние кучи (центр кучи ≤140px от дома) ≤12px потолок 6 в 20px; дальние кучи (>140px) ≤24px потолок 4 — тонкое гало у дальней кучи, не 60px-кольцо-сборщик (всасывало колонию к дальней куче «кучка вдали от норки»; 12px для всех делало дальние кучи «неохотно»). */
    public static final int FOOD_PULL_NEAR_PX = 12;
    public static final int FOOD_PULL_NEAR_CAP = 6;
    public static final int FOOD_PULL_FAR_HOME_PX = 140;
    public static final int FOOD_PULL_FAR_PX = 24;
    public static final int FOOD_PULL_FAR_CAP = 4;

    /** Эндшпиль: когда куч осталось ≤FOOD_PULL_ENDGAME_PILES, дальнее притяжение к куче расширяется (24→96px, потолок толпы 6 в внутреннем кольце 30px) — хвост последней дальней кучи (>260px, где тропа не гонит и extreme home-pull тянет ОТ кучи) допивается за тысячи тиков, а не застревает на десятки тысяч случайного блуждания. Только при ≤2 кучах (не «колонна» в основной фазе — та выключена), только гало у кучи; размазывание/тропа в основной фазе не тронуты. */
    public static final int FOOD_PULL_ENDGAME_PILES = 2;
    public static final int FOOD_PULL_ENDGAME_PX = 96;
    public static final int FOOD_PULL_ENDGAME_CAP = 6;

    /** Эндшпиль: делитель дальней тропы 3→1 когда куч ≤FOOD_PULL_ENDGAME_PILES (тонкий след к последней куче реально ведут на всём поле, не только до 260px; в основной фазе за 140px остаётся /3 — колонны вдали нет). */
    public static final int TRAIL_FAR_DIV_ENDGAME = 1;

    /** Дрейф наружу: только d>260px без меток в 40px и еды в 90px (+1, не мельтешить в мёртвой зоне 260+; у тропы/еды выключено). */
    public static final int DRIFT_OUTWARD_MIN_PX = 260;
    public static final int DRIFT_MARK_PX = 40;
    public static final int DRIFT_FOOD_PX = 90;
    public static final int SPAWN_FAN_RINGS = 8;
    public static final int SPAWN_ATTEMPTS = 64;
    public static final int SPAWN_FALLBACK_RINGS = 14;

    /** Сетка феромона: мир 400×400, клетка 5px → 80×80 ячеек (индекс запаха вместо перебора HashMap меток — хотспот smellAt/испарения при тысячах меток). */
    public static final int MARK_GRID_COLS = WORLD_WIDTH / ENTITY_WIDTH;
    public static final int MARK_GRID_ROWS = WORLD_HEIGHT / ENTITY_HEIGHT;

    /** Базовая вероятность выхода нового фуражира за тик без сигнала о еде (колония всегда держит скаутов). */
    public static final double RECRUIT_BASE_P = 0.015;

    /** Прирост вероятности спавна на каждый недавний возврат муравья с едой. */
    public static final double RECRUIT_SCALE = 0.1;

    /** Затухание сигнала рекрутинга за тик (множитель). */
    public static final double RECRUIT_DECAY_PER_TICK = 0.02;

    /** Потолок вероятности спавна нового муравья за тик. */
    public static final double RECRUIT_MAX_P = 0.25;

    /** Число тиков без принесённой еды, после которых симуляция останавливается. */
    public static final int STOP_GRACE_TICKS = 500;

    /** Радиус «рядом с норкой», клеток мира. Муравей дальше — «далеко от дома». */
    public static final int HOME_RADIUS_CELLS = 2;

    /** Сколько последних дампов держать для тренда занятости регионов (мин/макс/среднее). */
    public static final int OCCUPANCY_WINDOW = 10;
}
