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
    BARS("Shutter", "Затвор", .96f, 350, 0, 0xff141320);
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

    boolean hasCenter() {
        return switch (this) {
            case PUNCH,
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
            case JOLT,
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
                || this == MELT
                || this == GLITCH
                || this == TAPE
                || this == RAYS
                || this == STREAKS
                || this == BURN;
    }

    boolean tinted() {
        return switch (this) {
            case INK, RAYS, MANGA, STREAKS, NEON, ECHO, LIGHT, BURN, NOIR, HALO, BARS -> true;
            default -> false;
        };
    }
}
