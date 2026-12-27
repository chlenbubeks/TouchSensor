package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

/** Stable serialized Impact FX mode order. Labels never enter filenames or expressions. */
enum CutStyle {
    PUNCH("Punch in", "Наезд", .88f, 260, 0, 0xffb5caff),
    JOLT("Shake", "Тряска", .79f, 360, 28, 0xffb5caff),
    ROLL("Tilt snap", "Крен", .7f, 310, 18, 0xffb5caff),
    SWIPE("Whip", "Рывок", .78f, 270, 0, 0xffb5caff),
    STRETCH("Stretch", "Растяжка", .86f, 320, 90, 0xffb5caff),
    WAVE("Shockwave", "Волна", .86f, 420, 0, 0xffb5caff),

    INK("Ink hit", "Тушь", .94f, 150, 0, 0xffffead3),
    RAYS("Speed lines", "Лучи", .86f, 400, 0, 0xfffff2da),
    MANGA("Manga dots", "Манга", .95f, 430, 30, 0xffeee6da),
    STREAKS("Dash", "Штрихи", .88f, 300, -14, 0xffffe8a4),
    INVERSE("Negative", "Негатив", .97f, 140, 0, 0xffc7c0ff),
    NEON("Edge glow", "Контур", .95f, 300, 0, 0xff6af5ff),

    RGB("RGB split", "Сдвиг RGB", .82f, 260, 0, 0xff9affde),
    ECHO("Double", "Двоение", .92f, 400, -25, 0xff72eacb),
    GLITCH("Glitch", "Глитч", .9f, 270, 0, 0xff7ae4cc),
    TAPE("Tape", "Кассета", .82f, 420, 0, 0xff7ae4cc),
    MELT("Heat wave", "Марево", .86f, 450, 15, 0xff7ae4cc),
    MIRROR("Split lens", "Зеркала", .92f, 350, 0, 0xff7ae4cc),

    LIGHT("Flash", "Вспышка", .75f, 180, 0, 0xfffff2e7),
    BURN("Film burn", "Засветка", .9f, 500, -30, 0xffff713a),
    NOIR("Noir", "Нуар", .95f, 470, 0, 0xffc8deff),
    HALO("Soft glow", "Сияние", .94f, 500, 0, 0xffffd6aa),
    ZOOM("Zoom blur", "Зум-блюр", .92f, 310, 0, 0xffffc793),
    BARS("Shutter", "Затвор", .96f, 350, 0, 0xff141320),

    KICK("Kick shake", "Отдача", .83f, 310, 12, 0xffffb078),
    HANDHELD("Handheld", "С рук", .78f, 1100, 0, 0xffffb078),
    SPIN("Roll shake", "Качка", .72f, 420, 13, 0xffffb078),
    BASS("Bass bounce", "Бас", .84f, 390, 90, 0xffffb078),
    JITTER("Jitter", "Дрожь", .78f, 360, 24, 0xffffb078),
    QUAKE("Quake", "Тремор", .84f, 530, 5, 0xffffb078),

    DRAG("Drag blur", "Шлейф", .90f, 360, 13, 0xffa4f9e3),
    GHOST("Ghost trail", "Фантом", .84f, 480, -12, 0xff94eaff),
    SLITS("Slit cut", "Полосы", .89f, 340, 0, 0xffa4f9e3),
    SNAP("Jerk snap", "Джерк", .83f, 280, -13, 0xffa4f9e3),
    ELASTIC("Elastic", "Пружина", .83f, 510, 0, 0xffa4f9e3),
    SCAN("Scan lock", "Развёртка", .91f, 610, 90, 0xffa4f9e3),

    SORT("Pixel sort", "Сортировка", .94f, 470, 0, 0xffddbeff),
    PRISM("Prism", "Призма", .83f, 360, 9, 0xffddbeff),
    STARS("Star glints", "Искры", .94f, 560, 9, 0xffffefd3),
    PIXELS("LED grid", "LED-сетка", .88f, 430, 0, 0xffddbeff),
    DUOTONE("Duotone", "Дуотон", .98f, 380, 0, 0xffff906f),
    LASER("Laser edge", "Лазер", .94f, 510, -14, 0xff83ffe0);
    final String en, ru;
    final float strength;
    final int ms, angle, tint;

    CutStyle(String en, String ru, float strength, int ms, int angle, int tint) {
        this.en = en;
        this.ru = ru;
        this.strength = strength;
        this.ms = ms;
        this.angle = angle;
        this.tint = tint;
    }

    static final CutStyle[] ALL = values();

    static String[] names(boolean russian) {
        String[] result = new String[ALL.length];
        for (int i = 0; i < result.length; i++) result[i] = russian ? ALL[i].ru : ALL[i].en;
        return result;
    }

    int frames(int fps) {
        return Math.max(2, Math.round(ms * fps / 1000f));
    }

    String label() {
        return tr(en, ru);
    }

    boolean shake() {
        return this == JOLT || ordinal() >= KICK.ordinal() && ordinal() <= QUAKE.ordinal();
    }

    boolean drag() {
        return ordinal() >= DRAG.ordinal() && ordinal() <= SCAN.ordinal();
    }

    String detailLabel() {
        if (shake()) return tr("Frequency ×", "Частота ×");
        return switch (this) {
            case DRAG, GHOST -> tr("Trail length ×", "Длина шлейфа ×");
            case SLITS, STARS -> tr("Density ×", "Плотность ×");
            case SNAP, ELASTIC -> tr("Rebound ×", "Отскок ×");
            case SCAN -> tr("Scan width ×", "Ширина полосы ×");
            case SORT -> tr("Run length ×", "Длина ряда ×");
            case PRISM -> tr("Dispersion ×", "Дисперсия ×");
            case PIXELS -> tr("Pixel size ×", "Размер пикселя ×");
            case DUOTONE -> tr("Contrast ×", "Контраст ×");
            case LASER -> tr("Edge width ×", "Толщина контура ×");
            default -> tr("Detail", "Детали");
        };
    }

    boolean hasCenter() {
        return switch (this) {
            case KICK,
                            HANDHELD,
                            SPIN,
                            BASS,
                            JITTER,
                            QUAKE,
                            SLITS,
                            SNAP,
                            ELASTIC,
                            SCAN,
                            PRISM,
                            LASER,
                            PUNCH,
                            JOLT,
                            ROLL,
                            SWIPE,
                            STRETCH,
                            WAVE,
                            MELT,
                            MIRROR,
                            ZOOM,
                            MANGA,
                            RAYS,
                            STREAKS,
                            BURN ->
                    true;
            default -> false;
        };
    }

    boolean directed() {
        return switch (this) {
            case KICK,
                            HANDHELD,
                            SPIN,
                            BASS,
                            JITTER,
                            QUAKE,
                            DRAG,
                            GHOST,
                            SLITS,
                            SNAP,
                            ELASTIC,
                            SCAN,
                            PRISM,
                            STARS,
                            LASER,
                            JOLT,
                            ROLL,
                            SWIPE,
                            STRETCH,
                            MELT,
                            MIRROR,
                            RGB,
                            ECHO,
                            GLITCH,
                            TAPE,
                            MANGA,
                            RAYS,
                            STREAKS,
                            BURN ->
                    true;
            default -> false;
        };
    }

    boolean detailed() {
        return this != LIGHT && this != INVERSE && this != NOIR && this != BARS;
    }

    boolean seeded() {
        return this == JOLT
                || this == HANDHELD
                || this == JITTER
                || this == QUAKE
                || this == SLITS
                || this == STARS
                || this == SORT
                || this == MELT
                || this == GLITCH
                || this == TAPE
                || this == RAYS
                || this == STREAKS
                || this == BURN;
    }

    boolean tinted() {
        return switch (this) {
            case GHOST,
                            DUOTONE,
                            STARS,
                            LASER,
                            INK,
                            RAYS,
                            MANGA,
                            STREAKS,
                            NEON,
                            ECHO,
                            LIGHT,
                            BURN,
                            NOIR,
                            HALO,
                            BARS ->
                    true;
            default -> false;
        };
    }
}
