package com.nodeframe.mobile;

import android.graphics.Matrix;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

public final class GraphDocument {
    public static final class Parameter {
        public final String label;
        public final float defaultValue;
        public final float min;
        public final float max;
        public final float step;
        public final String[] choices;

        Parameter(String label, float defaultValue, float min, float max, float step) {
            this.label = label;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.step = step;
            choices = new String[0];
        }
        Parameter(String label, int defaultValue, String[] choices) {
            this.label = label;
            this.defaultValue = defaultValue;
            this.min = 0;
            this.max = choices.length - 1;
            this.step = 1;
            this.choices = choices;
        }
    }

    private static Parameter p(String label, float value, float min, float max, float step) {
        return new Parameter(label, value, min, max, step);
    }

    private static Parameter c(String label, int value, String... choices) {
        return new Parameter(label, value, choices);
    }

    private static Parameter[] lfoParameters() {
        return new Parameter[]{c("Форма", 0, "Sine", "Triangle", "Saw", "Square", "Ramp", "Gaussian"),
                p("Частота, Гц", 1, 0, 12, .01f), p("Амплитуда", 1, -10, 10, .01f),
                p("Смещение", 0, -10, 10, .01f), p("Фаза, циклы", 0, -1, 1, .01f),
                p("Форма пика", 0, -1, 1, .01f),
                c("Условие сброса", 0, "Rising", "While On", "Falling", "While Off"),
                c("Сброс", 0, "Выкл.", "Вкл.")};
    }

    static final List<Parameter> COMMON = Collections.unmodifiableList(Arrays.asList(
            c("Обход ноды", 0, "Выкл.", "Вкл."),
            p("Ширина выхода, px (0 = авто)", 0, 0, 1920, 1),
            p("Высота выхода, px (0 = авто)", 0, 0, 1080, 1),
            c("Подгонка выхода", 0, "Contain", "Cover", "Stretch"),
            c("Фильтр выхода", 1, "Nearest", "Linear"),
            p("Непрозрачность выхода", 1, 0, 1, .01f)));

    public enum Category { TOP, MATH, AUDIO }

    public enum Type {
        VIDEO("Video", "Movie File In", c("Режим воспроизведения", 0, "Timeline", "Sequential", "Specify Index"),
                c("Воспроизведение", 1, "Выкл.", "Вкл."), p("Скорость", 1, -16, 16, .01f),
                p("Позиция", 0, -1_000_000, 1_000_000, .01f), c("Единицы позиции", 0, "Movie Frames", "Seconds", "Fraction"),
                c("Cue", 0, "Выкл.", "Вкл."), p("Cue, с", 0, 0, 2_147_483, .01f),
                c("Обрезка", 0, "Выкл.", "Вкл."), p("Начало, с", 0, 0, 2_147_483, .01f),
                p("Конец, с (0 = конец файла)", 0, 0, 2_147_483, .01f),
                c("До начала", 1, "Hold", "Cycle", "Mirror", "Zero"),
                c("После конца", 1, "Hold", "Cycle", "Mirror", "Zero"),
                c("Интерполяция кадров", 0, "Выкл.", "Вкл."), c("Альфа в нижней половине", 0, "Выкл.", "Вкл.")),
        IMAGE("Image", "Изображение", c("Альфа в нижней половине", 0, "Выкл.", "Вкл.")),
        TRANSFORM("Transform", "Трансформация"),
        OUTPUT("Output", "Вывод"),
        BLOB_TRACK("BlobTrack", "Blob Track",
                new Parameter("Порог яркости", .60f, 0f, 1f, .01f),
                new Parameter("Мин. доля площади", .004f, 0f, 1f, .001f),
                new Parameter("Толщина рамки, px", 2f, 0f, 100f, .1f),
                new Parameter("Объединение при зазоре, px", 0f, 0f, 720f, .1f),
                new Parameter("Макс. дистанция движения, px", 154f, 0f, 1280f, .1f),
                new Parameter("Красный", .345f, 0f, 1f, .01f),
                new Parameter("Зелёный", .969f, 0f, 1f, .01f),
                new Parameter("Синий", .682f, 0f, 1f, .01f),
                new Parameter("Отступ рамки, px", 0f, 0f, 720f, .1f),
                new Parameter("Вес новой позиции", .55f, 0f, 1f, .01f),
                c("Mono Source", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB", "RGBA"),
                p("Макс. доля площади", 1f, 0f, 1f, .001f),
                c("Delete Nearby Blobs", 0, "Выкл.", "Вкл."),
                p("Макс. число областей", 24, 1, 128, 1),
                p("Интервал трекинга, мс", 66.67f, 0, 500, 1),
                p("Непрозрачность рамки", 1f, 0f, 1f, .01f),
                c("Полярность", 0, "Bright", "Dark"), c("Показывать", 0, "Box", "Center", "Both")),
        CHROMA_KEY("ChromaKey", "Chroma Key",
                new Parameter("Красный", 0f, 0f, 1f, .01f),
                new Parameter("Зелёный", 1f, 0f, 1f, .01f),
                new Parameter("Синий", 0f, 0f, 1f, .01f),
                new Parameter("Допуск", .35f, 0f, 1f, .01f),
                new Parameter("Мягкость", .12f, 0f, 1f, .01f), c("Метод", 0, "RGB distance", "HSV range"),
                p("Оттенок от, °", 80, 0, 360, 1), p("Оттенок до, °", 160, 0, 360, 1),
                p("Насыщенность от", .3f, 0, 1, .01f), p("Насыщенность до", 1, 0, 1, .01f),
                p("Яркость от", .2f, 0, 1, .01f), p("Яркость до", 1, 0, 1, .01f),
                c("Вывод", 0, "Keyed image", "Matte")),
        BLUR("Blur", "Blur",
                new Parameter("Радиус X, px", 6f, 0f, 32f, 1f), p("Радиус Y, px (−1 = X)", -1, -1, 1280, 1),
                c("Фильтр", 0, "Box", "Gaussian", "Triangle"),
                c("Границы", 0, "Hold", "Repeat", "Mirror", "Transparent")),
        LEVEL("Level", "Level",
                new Parameter("Яркость", 0f, -1f, 1f, .01f),
                new Parameter("Контраст", 1f, 0f, 3f, .01f),
                new Parameter("Гамма", 1f, .1f, 4f, .01f),
                new Parameter("Непрозрачность", 1f, 0f, 1f, .01f),
                p("Чёрный на входе", 0, 0, 1, .01f), p("Белый на входе", 1, 0, 1, .01f),
                p("Чёрный на выходе", 0, 0, 1, .01f), p("Белый на выходе", 1, 0, 1, .01f),
                c("Инверсия", 0, "Выкл.", "Вкл.")),
        HSV_ADJUST("HSVAdjust", "HSV Adjust",
                new Parameter("Оттенок, °", 0f, -180f, 180f, 1f),
                new Parameter("Насыщенность", 1f, 0f, 2f, .01f),
                new Parameter("Яркость", 1f, 0f, 2f, .01f), p("Центр оттенка, °", 120, 0, 360, 1),
                p("Ширина оттенка, °", 360, 0, 360, 1), p("Мягкость, °", 0, 0, 180, 1)),
        INVERT("Invert", "Invert",
                new Parameter("Сила инверсии", 1f, 0f, 1f, .01f), c("Red", 1, "Выкл.", "Вкл."),
                c("Green", 1, "Выкл.", "Вкл."), c("Blue", 1, "Выкл.", "Вкл."), c("Alpha", 0, "Выкл.", "Вкл.")),
        EDGE_DETECT("EdgeDetect", "Edge Detect",
                new Parameter("Сила контуров", 1f, 0f, 4f, .01f),
                c("Канал", 0, "Luminance", "Red", "Green", "Blue", "Alpha"), p("Шаг, px", 1, 1, 24, 1),
                c("Вывод", 0, "Edges", "Overlay"), p("Красный", 1, 0, 1, .01f),
                p("Зелёный", 1, 0, 1, .01f), p("Синий", 1, 0, 1, .01f)),
        PIXELATE("Pixelate", "Pixelate",
                new Parameter("Ширина блока, px", 10f, 1f, 64f, 1f),
                p("Высота блока, px (−1 = ширина)", -1, -1, 2560, 1), p("Смешивание", 1, 0, 1, .01f)),
        MIRROR("Mirror", "Mirror",
                new Parameter("По горизонтали", 1f, 0f, 1f, 1f),
                new Parameter("По вертикали", 0f, 0f, 1f, 1f), p("Ось X", .5f, 0, 1, .01f),
                p("Ось Y", .5f, 0, 1, .01f), p("Угол, °", 0, -180, 180, 1),
                c("Границы", 0, "Hold", "Repeat", "Mirror", "Transparent")),
        THRESHOLD("Threshold", "Threshold",
                new Parameter("Порог яркости", .5f, 0f, 1f, .01f),
                c("Канал", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average"),
                c("Условие", 0, "≥", "<", ">", "≤"), c("Вывод", 0, "Matte", "Source alpha")),
        NULL("Null", 1),
        COMPOSITE("Composite", 4, c("Режим", 0, "Over", "Add", "Multiply", "Screen", "Difference",
                "Subtract", "Min", "Max", "Overlay", "Hard Light", "Soft Light", "Dodge", "Burn", "Exclusion",
                "Under", "Atop", "Inside", "Outside", "Xor", "Average", "Divide"),
                p("Смешивание", 1, 0, 1, .01f), c("Подгонка слоя", 0, "Fit", "Fill", "Stretch",
                        "Fit Horizontal", "Fit Vertical", "Native"), c("Фильтр слоя", 1, "Nearest", "Linear"),
                c("Обратный порядок слоёв", 0, "Выкл.", "Вкл."),
                c("Неподвижный слой", 0, "Input 1", "Input 2", "Input 3", "Input 4"),
                c("Выбрать вход", 0, "Выкл.", "Вкл."), p("Индекс входа", 0, 0, 3, 1),
                p("Смещение слоя X", 0, -1, 1, .01f), p("Смещение слоя Y", 0, -1, 1, .01f),
                p("Масштаб слоя", 1, 0, 4, .01f), p("Поворот слоя, °", 0, -180, 180, 1),
                c("Смешивание старых проектов", 0, "Выкл.", "Вкл."),
                c("Выравнивание по X", 0, "Center", "Left", "Right"),
                c("Выравнивание по Y", 0, "Center", "Top", "Bottom")),
        SWITCH("Switch", 4, p("Индекс входа", 0, -128, 128, .01f), c("Плавное переключение", 0, "Выкл.", "Вкл."),
                c("За пределами", 0, "Clamp", "Loop", "ZigZag")),
        SELECT("Select", 0),
        CACHE("Cache", 1, p("Кадров в памяти", 16, 1, 120, 1),
                p("Кадров назад", 0, -119, 119, .01f), c("Заморозить кеш", 0, "Выкл.", "Вкл."),
                p("Шаг, кадры", 1, 1, 120, 1), c("Интерполяция", 0, "Выкл.", "Вкл."),
                c("Сброс", 0, "Выкл.", "Вкл.")),
        FEEDBACK("Feedback", 2, p("Остаток прошлого кадра", .82f, 0, 1, .01f),
                p("Масштаб прошлого кадра", 1.02f, .7f, 1.3f, .01f),
                p("Поворот за кадр, °", 0, -30, 30, .1f), p("Смещение X", 0, -.2f, .2f, .001f),
                p("Смещение Y", 0, -.2f, .2f, .001f), c("Сброс истории", 0, "Нет", "Да")),
        TIME_MACHINE("Time Machine", 2, p("Кадров в памяти", 24, 1, 120, 1),
                p("Задержка, кадры", 8, 0, 119, 1), c("Карта задержки", 0, "Светлое позже", "Тёмное позже"),
                p("Кадр для чёрного", -119, -119, 0, 1), p("Кадр для белого", 0, -119, 0, 1)),
        DISPLACE("Displace", 2, p("Смещение X", .08f, -1, 1, .01f), p("Смещение Y", .08f, -1, 1, .01f),
                c("Каналы карты", 0, "Red / Green", "Luminance", "Red / Blue", "Custom"),
                c("Края", 0, "Clamp", "Repeat", "Transparent"), p("Середина X", .5f, 0, 1, .01f),
                p("Середина Y", .5f, 0, 1, .01f), c("Учитывать пропорции", 0, "Выкл.", "Вкл."),
                p("Сдвиг карты X", 0, -1, 1, .01f), p("Сдвиг карты Y", 0, -1, 1, .01f),
                c("Канал X", 1, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Канал Y", 2, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Ось Y вверх", 0, "Выкл.", "Вкл.")),
        NOISE("Noise", 0, p("Масштаб", 6, 1, 100, .1f), p("Seed", 0, -100, 100, 1),
                p("Скорость", .5f, -4, 4, .01f), p("Октавы", 3, 1, 8, 1), p("Яркость", 1, 0, 2, .01f),
                c("Режим", 0, "Mono", "RGB"), p("Контраст", 1, 0, 4, .01f),
                p("Смещение X", 0, -4, 4, .01f), p("Смещение Y", 0, -4, 4, .01f),
                c("Алгоритм", 0, "Smooth Value", "Perlin", "White", "Cell"),
                p("Усиление гармоник", .5f, 0, 1, .01f), p("Степень", 1, .1f, 8, .01f),
                c("Учитывать пропорции", 0, "Выкл.", "Вкл.")),
        RAMP("Ramp", 0, c("Форма", 0, "Linear", "Radial", "Angular", "Diamond"),
                p("Угол, °", 0, 0, 360, 1), p("Повтор", 1, .1f, 12, .01f),
                p("Фаза", 0, -1, 1, .01f), c("За краем", 0, "Clamp", "Repeat", "Mirror"),
                p("Центр X", .5f, 0, 1, .01f), p("Центр Y", .5f, 0, 1, .01f),
                p("Начало R", 0, 0, 1, .01f), p("Начало G", 0, 0, 1, .01f), p("Начало B", 0, 0, 1, .01f),
                p("Конец R", 1, 0, 1, .01f), p("Конец G", 1, 0, 1, .01f), p("Конец B", 1, 0, 1, .01f),
                p("Начало A", 1, 0, 1, .01f), p("Конец A", 1, 0, 1, .01f),
                c("Интерполяция", 0, "Linear", "Smooth", "Step")),
        CONSTANT("Constant", 0, p("Красный", .2f, 0, 1, .01f), p("Зелёный", .4f, 0, 1, .01f),
                p("Синий", .9f, 0, 1, .01f), p("Альфа", 1, 0, 1, .01f),
                c("Единицы RGBA", 0, "Unit", "8 bit", "16 bit"), c("Умножить RGB на альфу", 0, "Выкл.", "Вкл.")),
        CIRCLE("Circle", 0, p("Центр X", .5f, 0, 1, .01f), p("Центр Y", .5f, 0, 1, .01f),
                p("Радиус X", .22f, 0, 1, .01f), p("Радиус Y", .22f, 0, 1, .01f),
                p("Толщина контура (0 = заливка)", 0, 0, .3f, .005f), p("Угол, °", 0, -180, 180, 1),
                p("Красный", 1, 0, 1, .01f), p("Зелёный", 1, 0, 1, .01f),
                p("Синий", 1, 0, 1, .01f), p("Альфа", 1, 0, 1, .01f),
                p("Стороны (0 = эллипс)", 0, 0, 128, 1), p("Начало дуги, °", 0, -360, 360, 1),
                p("Длина дуги, °", 360, -360, 360, 1), c("Сглаживание", 1, "Выкл.", "Вкл."),
                c("Единицы радиуса", 0, "Fraction Aspect", "Fraction", "Pixels")),
        RECTANGLE("Rectangle", 0, p("Центр X", .5f, 0, 1, .01f), p("Центр Y", .5f, 0, 1, .01f),
                p("Ширина", .5f, 0, 1, .01f), p("Высота", .5f, 0, 1, .01f),
                p("Скругление", 0, 0, .3f, .005f), p("Угол, °", 0, -180, 180, 1),
                p("Красный", 1, 0, 1, .01f), p("Зелёный", 1, 0, 1, .01f),
                p("Синий", 1, 0, 1, .01f), p("Альфа", 1, 0, 1, .01f),
                p("Толщина контура (0 = заливка)", 0, 0, .3f, .005f),
                c("Сглаживание", 1, "Выкл.", "Вкл."), c("Единицы размера", 0, "Fraction", "Pixels", "Fraction Aspect")),
        TEXT("Text", 0, p("Позиция X", .5f, 0, 1, .01f), p("Позиция Y", .5f, 0, 1, .01f),
                p("Размер относительно высоты", .14f, .01f, 1, .01f), c("Выравнивание", 1, "Left", "Center", "Right"),
                p("Межстрочный интервал", 1.2f, .5f, 3, .05f), c("Шрифт", 0, "Sans", "Serif", "Mono"),
                c("Начертание", 0, "Normal", "Bold", "Italic", "Bold Italic"),
                p("Красный", 1, 0, 1, .01f), p("Зелёный", 1, 0, 1, .01f),
                p("Синий", 1, 0, 1, .01f), p("Альфа", 1, 0, 1, .01f),
                c("Вертикаль", 0, "Center", "Top", "Bottom"), p("Макс. ширина", 1, .01f, 1, .01f),
                c("Перенос строк", 0, "Выкл.", "Вкл.")),
        CROP("Crop", 1, p("Слева", 0, -1, 1, .01f), p("Сверху", 0, -1, 1, .01f),
                p("Справа", 0, -1, 1, .01f), p("Снизу", 0, -1, 1, .01f),
                c("Размер", 0, "Обрезать", "Оставить холст"), c("Границы", 2, "Hold", "Repeat", "Transparent", "Mirror")),
        FIT("Fit", 1, c("Режим", 0, "Contain", "Cover", "Stretch", "Native", "Fit Horizontal", "Fit Vertical"),
                p("Смещение X", 0, -.5f, .5f, .01f), p("Смещение Y", 0, -.5f, .5f, .01f),
                p("Масштаб", 1, 0, 3, .01f), p("Ширина", 1280, 16, 1920, 1), p("Высота", 720, 16, 1080, 1),
                c("Выровнять X", 1, "Left", "Center", "Right"), c("Выровнять Y", 1, "Top", "Center", "Bottom"),
                p("Фон R", 0, 0, 1, .01f), p("Фон G", 0, 0, 1, .01f), p("Фон B", 0, 0, 1, .01f), p("Фон A", 0, 0, 1, .01f)),
        FLIP("Flip", 1, c("Горизонталь", 0, "Выкл.", "Вкл."), c("Вертикаль", 0, "Выкл.", "Вкл."),
                c("Переставить оси", 0, "Off", "Transpose", "Anti-transpose")),
        RESOLUTION("Resolution", 1, p("Ширина", 320, 1, 1920, 1), p("Высота", 180, 1, 1080, 1),
                c("Фильтр", 1, "Nearest", "Linear"), c("Режим", 2, "Contain", "Cover", "Stretch"),
                c("Качественное уменьшение", 0, "Выкл.", "Вкл.")),
        TILE("Tile", 1, p("Повторы X", 2, .1f, 16, .1f), p("Повторы Y", 2, .1f, 16, .1f),
                p("Сдвиг X", 0, -1, 1, .01f), p("Сдвиг Y", 0, -1, 1, .01f),
                c("Границы", 0, "Repeat", "Mirror", "Clamp", "Transparent"), p("Обрезка слева", 0, 0, 1, .01f),
                p("Обрезка справа", 0, 0, 1, .01f), p("Обрезка сверху", 0, 0, 1, .01f),
                p("Обрезка снизу", 0, 0, 1, .01f)),
        CORNER_PIN("CornerPin", "Corner Pin", 1, p("Верхний левый X", 0, -1, 2, .01f),
                p("Верхний левый Y", 0, -1, 2, .01f), p("Верхний правый X", 1, -1, 2, .01f),
                p("Верхний правый Y", 0, -1, 2, .01f), p("Нижний правый X", 1, -1, 2, .01f),
                p("Нижний правый Y", 1, -1, 2, .01f), p("Нижний левый X", 0, -1, 2, .01f),
                p("Нижний левый Y", 1, -1, 2, .01f), c("Фильтр", 1, "Nearest", "Linear"), c("Режим", 0, "Pin", "Extract")),
        LENS_DISTORT("LensDistort", "Lens Distort", 1, p("Радиальная дисторсия K1", 0, -2, 2, .01f),
                p("Радиальная дисторсия K2", 0, -2, 2, .01f), p("Центр X", .5f, 0, 1, .01f),
                p("Центр Y", .5f, 0, 1, .01f), p("Масштаб", 1, .1f, 3, .01f),
                c("Края", 0, "Transparent", "Clamp", "Repeat"), p("Радиальная K3", 0, -2, 2, .01f),
                p("Тангенциальная P1", 0, -2, 2, .01f), p("Тангенциальная P2", 0, -2, 2, .01f),
                c("Обратная дисторсия", 0, "Выкл.", "Вкл.")),
        BLOOM("Bloom", 1, p("Порог", .7f, 0, 1, .01f), p("Мягкость порога", .15f, 0, 1, .01f),
                p("Радиус, px", 30, 0, 160, 1), p("Интенсивность", .9f, 0, 5, .01f),
                c("Режим", 0, "Add", "Screen", "Glow with alpha", "Input", "Preprocess", "Opaque glow"),
                p("Чёрный на входе", 0, 0, 1, .01f), p("Гамма на входе", 1, .05f, 10, .01f),
                p("Яркость на входе", 1, 0, 10, .01f), p("Мин. доля радиуса", .2f, 0, 1, .01f),
                p("Макс. доля радиуса", 1, 0, 1, .01f), p("S-кривая", 0, 0, 1, .01f),
                p("Заполнение", 0, 0, 1, .01f), p("Усиление фона", 1, 0, 10, .01f)),
        LUMA_BLUR("LumaBlur", "Luma Blur", 2, p("Мин. радиус, px", 0, 0, 64, 1),
                p("Макс. радиус, px", 36, 0, 160, 1), p("Гамма карты", 1, .05f, 5, .01f),
                c("Инверсия карты", 0, "Выкл.", "Вкл."),
                c("Канал карты", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average"),
                p("Чёрный карты", 0, 0, 1, .01f), p("Белый карты", 1, 0, 1, .01f)),
        MONOCHROME("Monochrome", 1, c("Канал", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "Average", "Custom", "RGBA Average"),
                p("Смешивание", 1, 0, 1, .01f), p("Вес R", .2126f, 0, 1, .001f),
                p("Вес G", .7152f, 0, 1, .001f), p("Вес B", .0722f, 0, 1, .001f),
                p("Оттенок R", 1, 0, 1, .01f), p("Оттенок G", 1, 0, 1, .01f),
                p("Оттенок B", 1, 0, 1, .01f),
                c("Альфа", 0, "Preserve", "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average")),
        RGB_KEY("RGBKey", "RGB Key", 1, p("Красный", 0, 0, 1, .01f), p("Зелёный", 1, 0, 1, .01f),
                p("Синий", 0, 0, 1, .01f), p("Допуск", .22f, 0, 1, .01f),
                p("Мягкость", .10f, 0, 1, .01f), p("Сила удаления оттенка", 0, 0, 1, .01f),
                c("Вывод", 0, "RGBA", "Маска", "Инвертированная маска"), c("Метод", 1, "RGB distance", "Channel ranges"),
                p("R от", 0, 0, 1, .01f), p("R до", .36f, 0, 1, .01f),
                p("R мягкость снизу", 0, 0, 1, .01f), p("R мягкость сверху", .08f, 0, 1, .01f),
                p("G от", .45f, 0, 1, .01f), p("G до", 1, 0, 1, .01f),
                p("G мягкость снизу", .08f, 0, 1, .01f), p("G мягкость сверху", 0, 0, 1, .01f),
                p("B от", 0, 0, 1, .01f), p("B до", .36f, 0, 1, .01f),
                p("B мягкость снизу", 0, 0, 1, .01f), p("B мягкость сверху", .08f, 0, 1, .01f),
                c("Инвертировать новую альфу", 0, "Выкл.", "Вкл."), c("Альфа", 0, "Source × New", "New")),
        MATTE("Matte", 3, c("Канал маски", 4, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average",
                "RGBA Average", "RGB Max", "RGBA Max"),
                c("Комбинация", 0, "Multiply", "Replace", "Min", "Max"),
                c("Инверсия", 0, "Выкл.", "Вкл."), p("Сила", 1, 0, 1, .01f),
                p("Уровень чёрного", 0, 0, 1, .01f), p("Уровень белого", 1, 0, 1, .01f),
                c("Поменять входы", 0, "Выкл.", "Вкл.")),
        LOOKUP("Lookup", 2, c("Индекс", 6, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB отдельно",
                "RGBA отдельно", "RGBA Average"),
                p("Строка таблицы", .5f, 0, 1, .01f), p("Сдвиг индекса", 0, -1, 1, .01f),
                p("Масштаб индекса", 1, -2, 2, .01f), p("Смешивание", 1, 0, 1, .01f),
                c("Линия UV", 0, "Выкл.", "Вкл."), p("Тёмное U", 0, 0, 1, .01f), p("Тёмное V", .5f, 0, 1, .01f),
                p("Светлое U", 1, 0, 1, .01f), p("Светлое V", .5f, 0, 1, .01f),
                p("Минимум индекса", 0, 0, 1, .01f), p("Максимум индекса", 1, 0, 1, .01f)),
        OPTICAL_FLOW("OpticalFlow", "Optical Flow", 1, p("Радиус поиска, px", 8, 1, 24, 1),
                p("Размер блока, px", 8, 3, 32, 1), p("Чувствительность", .04f, 0, .5f, .01f),
                p("Усиление", 1, 0, 8, .01f), c("Вывод", 0, "Vectors RG", "Magnitude", "Направление в цвете"),
                c("Сетка", 0, "Legacy", "1×1", "2×2", "4×4"), c("Качество", 1, "Low", "Medium", "High"),
                c("Ошибка в синем", 0, "Выкл.", "Вкл."), p("Доп. усиление Y", 1, 0, 8, .01f),
                c("Ручное время", 0, "Выкл.", "Вкл."), p("Отметка времени, с", 0, 0, 300, .01f),
                c("Единицы", 0, "Per frame (legacy)", "Screen widths/s")),
        SLOPE("Slope", 1, p("Шаг, px", 1, 1, 16, 1), p("Усиление", 1, 0, 10, .01f),
                c("Канал", 0, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Вывод", 0, "XY → RG", "Magnitude", "Normal map"), p("Нулевой уровень", .5f, 0, 1, .01f),
                c("Границы", 0, "Hold", "Repeat", "Transparent", "Mirror"),
                c("Канал Y", 0, "Same", "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average"),
                c("Ось Y вверх", 0, "Выкл.", "Вкл."),
                c("Разность", 0, "Previous / Next", "Previous / Current", "Current / Next")),
        GLSL("GLSL", 4, p("Параметр uValue", 1, -10, 10, .01f),
                p("Скорость uTime", 1, -4, 4, .01f), c("Кадры с uTime", 1, "Выкл.", "Вкл.")),
        TEXTURE_3D("Texture3D", "Texture 3D", 1, p("Глубина, кадры", 16, 1, 120, 1),
                p("Положение среза", 1, 0, 1, .01f), c("Интерполяция", 0, "Nearest", "Blend"),
                c("Плоскость среза", 0, "XY", "XZ", "YZ"), c("Тип", 0, "3D Texture", "2D Texture Array"),
                c("Активно", 1, "Выкл.", "Вкл."), p("Шаг, кадры", 1, 1, 120, 1),
                c("Сброс", 0, "Выкл.", "Вкл.")),
        DEVICE_IN("DeviceIn", "Device In", 0, c("Камера", 0, "Задняя", "Передняя"),
                p("Частота захвата", 24, 5, 60, 1), c("Зеркало", 0, "Выкл.", "Вкл."),
                p("Дополнительный поворот, °", 0, -180, 180, 1), c("Активно", 1, "Выкл.", "Вкл."),
                c("Захват", 1, "Выкл.", "Вкл."), p("Экспокоррекция, EV", 0, -6, 6, .1f)),
        MATH_CONSTANT("MathConstant", "Constant", 0, p("chan1", 1, -10, 10, .01f),
                p("chan2", 0, -10, 10, .01f), p("chan3", 0, -10, 10, .01f), p("chan4", 0, -10, 10, .01f),
                p("chan5", 0, -10, 10, .01f), p("chan6", 0, -10, 10, .01f)),
        MATH_NULL("Null", "Null", 1, p("Резервное значение", 0, -10, 10, .01f)),
        MATH_OP("Math", "Math", 2, c("Операция", 0, "Add", "Subtract", "Multiply", "Divide", "Min", "Max",
                "Power", "Modulo", "Average", "Length"),
                p("Резерв A", 0, -10, 10, .01f), p("Резерв B", 1, -10, 10, .01f),
                p("Прибавить до усиления", 0, -10, 10, .01f), p("Умножить на", 1, -10, 10, .01f),
                p("Прибавить после усиления", 0, -10, 10, .01f),
                c("Операция перед объединением", 0, "Off", "Negate", "Abs", "Sqrt", "Square", "Reciprocal"),
                c("Операция после объединения", 0, "Off", "Negate", "Abs", "Sqrt", "Square", "Reciprocal"),
                c("Округление", 0, "Off", "Floor", "Ceil", "Round")),
        LFO("LFO", "LFO", 2, lfoParameters()),
        MATH_RANGE("Range", "Range", 1, p("Вход от", 0, -5, 5, .01f), p("Вход до", 1, -5, 5, .01f),
                p("Выход от", 0, -5, 5, .01f), p("Выход до", 1, -5, 5, .01f),
                c("За пределами", 1, "Extrapolate", "Clamp", "Loop", "ZigZag"), p("Резервное значение", 0, -5, 5, .01f)),
        AUDIO_IN("AudioIn", "Audio In", 0, p("Усиление", 1, 0, 8, .01f), c("Активно", 1, "Выкл.", "Вкл.")),
        AUDIO_FILE("AudioFile", "Audio File In", 0, p("Усиление", 1, 0, 8, .01f),
                p("Скорость", 1, .1f, 4, .01f), c("Воспроизведение", 1, "Выкл.", "Вкл.")),
        AUDIO_ANALYZE("AudioAnalyze", "Audio Analyze", 1,
                c("Канал chan1", 0, "RMS", "Peak", "Bass", "Mid", "Treble"), p("Усиление", 1, 0, 8, .01f),
                p("Сглаживание, с", 0, 0, 5, .01f)),
        AUDIO_OUT("AudioOut", "Audio Out", 1, p("Громкость", 1, 0, 1, .01f),
                c("Без звука", 0, "Выкл.", "Вкл."), c("Активно", 1, "Выкл.", "Вкл.")),
        AUDIO_NULL("AudioNull", "Null", 1),
        AUDIO_COUNT("AudioCount", "Count", 3, p("Порог", .25f, 0, 1, .01f),
                p("Начальное значение", 0, -16, 16, 1), p("Шаг", 1, -16, 16, 1),
                c("Фронт", 0, "Rising", "Falling", "Both"),
                c("Предел", 0, "None", "Clamp", "Wrap"),
                p("Минимум", 0, -16, 16, 1), p("Максимум", 16, 0, 64, 1),
                c("Сброс", 0, "Выкл.", "Вкл."), c("Отдельный порог спада", 0, "Выкл.", "Вкл."),
                p("Порог спада", .25f, 0, 1, .01f), p("Задержка нового счёта, с", 0, 0, 30, .01f),
                c("Условие сброса", 0, "Rising", "While On", "Falling", "While Off")),
        AUDIO_LFO("AudioLFO", "LFO", 2, lfoParameters()),
        PLUGIN("Plugin", "Плагин", 0),
        SCREEN_IN("ScreenIn", "Screen In", 0),
        SCREEN_OUT("ScreenOut", "Screen Out", 1, p("Непрозрачность слоя", .75f, .05f, 1f, .01f));

        private final String namePrefix;
        private final String title;
        private final List<Parameter> parameters;
        private final int inputs;
        private final boolean advanced;

        Type(String namePrefix, String title, Parameter... parameters) {
            this(namePrefix, title, namePrefix.equals("Video") || namePrefix.equals("Image") ? 0 : 1,
                    false, parameters);
        }

        Type(String title, int inputs, Parameter... parameters) {
            this(title.replace(" ", ""), title, inputs, true, parameters);
        }

        Type(String namePrefix, String title, int inputs, Parameter... parameters) {
            this(namePrefix, title, inputs, true, parameters);
        }

        Type(String namePrefix, String title, int inputs, boolean advanced, Parameter... parameters) {
            this.namePrefix = namePrefix;
            this.title = title;
            this.inputs = inputs;
            this.advanced = advanced;
            this.parameters = Collections.unmodifiableList(Arrays.asList(parameters));
        }

        public boolean isSource() {
            return this == VIDEO || this == IMAGE;
        }

        public boolean isEffect() {
            return this == TRANSFORM || !isSource() && (advanced || !parameters.isEmpty());
        }

        public String title() {
            return title;
        }

        public String displayName() {
            if (this == TRANSFORM) return namePrefix;
            return this == VIDEO || isEffect() ? title : namePrefix;
        }

        public Category category() {
            switch (this) {
                case MATH_CONSTANT: case MATH_NULL: case MATH_OP: case LFO: case MATH_RANGE:
                    return Category.MATH;
                case AUDIO_IN: case AUDIO_FILE: case AUDIO_ANALYZE: case AUDIO_OUT:
                case AUDIO_NULL: case AUDIO_COUNT: case AUDIO_LFO:
                    return Category.AUDIO;
                default:
                    return Category.TOP;
            }
        }

        public boolean isMediaFile() { return isSource() || this == AUDIO_FILE; }

        public boolean hasSpectrumChannels() {
            return this == AUDIO_IN || this == AUDIO_FILE || this == AUDIO_ANALYZE || this == AUDIO_NULL;
        }

        public boolean hasExtraScalarChannels() {
            return this == MATH_CONSTANT || this == MATH_NULL || this == MATH_OP || this == MATH_RANGE;
        }

        public int channelIndex(String channel) {
            if (channel == null || category() == Category.TOP || this == AUDIO_OUT) return -1;
            switch (channel.trim().toLowerCase(Locale.ROOT)) {
                case "chan1": case "value": return 0;
                case "chan2": return hasExtraScalarChannels() || hasSpectrumChannels() ? 1 : -1;
                case "chan3": return hasExtraScalarChannels() || hasSpectrumChannels() ? 2 : -1;
                case "chan4": return hasExtraScalarChannels() || hasSpectrumChannels() ? 3 : -1;
                case "chan5": return hasExtraScalarChannels() || hasSpectrumChannels() ? 4 : -1;
                case "chan6": return hasExtraScalarChannels() || hasSpectrumChannels() ? 5 : -1;
                case "count": return this == AUDIO_COUNT ? 0 : -1;
                case "rms": case "level": return hasSpectrumChannels() ? 1 : -1;
                case "peak": return hasSpectrumChannels() ? 2 : -1;
                case "bass": case "low": return hasSpectrumChannels() ? 3 : -1;
                case "mid": case "middle": return hasSpectrumChannels() ? 4 : -1;
                case "treble": case "high": return hasSpectrumChannels() ? 5 : -1;
                default: return -1;
            }
        }

        public int inputs() { return inputs; }

        public boolean advanced() { return advanced; }

        public List<Parameter> parameters() {
            return parameters;
        }
    }

    public static final class AudioRoute {
        public final String uri;
        public final float gain;
        public final boolean muted;
        public final float speed;

        private AudioRoute(String uri, float gain, boolean muted, float speed) {
            this.uri = uri;
            this.gain = gain;
            this.muted = muted;
            this.speed = speed;
        }

        @Override public boolean equals(Object object) {
            if (!(object instanceof AudioRoute)) return false;
            AudioRoute other = (AudioRoute) object;
            return uri.equals(other.uri) && Float.compare(gain, other.gain) == 0
                    && muted == other.muted && Float.compare(speed, other.speed) == 0;
        }

        @Override public int hashCode() { return Objects.hash(uri, gain, muted, speed); }
    }

    private static final class BindingAdjustment {
        final float gain;
        final float offset;

        BindingAdjustment(float gain, float offset) {
            this.gain = gain;
            this.offset = offset;
        }
    }

    public static final class Node {
        public final String id;
        public final Type type;
        private final NodePlugin plugin;
        public float x;
        public float y;
        public String uri;
        public String label;
        public String inputId;
        private final String[] extraInputs;
        public String referenceId;
        public String text;
        public float scale = 1f;
        public float rotation;
        public float offsetX;
        public float offsetY;
        public float scaleX = 1f;
        public float scaleY = 1f;
        public float pivotX = .5f;
        public float pivotY = .5f;
        public float sampling = 1f;
        public float transformOrder;
        public float translateUnit;
        public float pivotUnit;
        public float growPixels;
        public float transformExtend;
        public float backgroundR;
        public float backgroundG;
        public float backgroundB;
        public float backgroundA;
        private String name;
        private final float[] values;
        private final Map<Integer, String> expressions = new LinkedHashMap<>();
        private final Map<Integer, BindingAdjustment> bindingAdjustments = new LinkedHashMap<>();
        private final float[] common = {0, 0, 0, 0, 1, 1};

        private Node(String id, Type type, float x, float y) {
            this(id, type, x, y, null);
        }

        private Node(String id, Type type, float x, float y, NodePlugin plugin) {
            this.id = id;
            this.type = type;
            this.plugin = plugin;
            this.x = x;
            this.y = y;
            extraInputs = new String[Math.max(0, inputCount() - 1)];
            text = plugin != null ? plugin.fragment()
                    : type == Type.TEXT ? "TouchSensor" : type == Type.GLSL ? TopShader.DEFAULT : "";
            List<Parameter> parameters = parameters();
            values = new float[parameters.size()];
            for (int index = 0; index < values.length; index++) {
                values[index] = parameters.get(index).defaultValue;
            }
        }

        public boolean hasInput() {
            return inputCount() > 0;
        }

        public NodePlugin plugin() { return plugin; }

        public int inputCount() { return plugin == null ? type.inputs() : plugin.inputCount(); }

        public String inputLabel(int port) {
            return plugin == null ? "Вход " + (port + 1) : plugin.inputLabel(port);
        }

        public List<Parameter> parameters() { return plugin == null ? type.parameters() : plugin.parameters(); }

        public String input(int port) {
            if (port < 0 || port >= inputCount()) return null;
            return port == 0 ? inputId : extraInputs[port - 1];
        }

        private void setInput(int port, String id) {
            if (port == 0) inputId = id;
            else extraInputs[port - 1] = id;
        }

        public boolean hasOutput() {
            return type != Type.OUTPUT && type != Type.AUDIO_OUT && type != Type.SCREEN_OUT;
        }

        public String name() {
            return name;
        }

        public String title() {
            return plugin == null ? type.title : plugin.name();
        }

        public float value(int index) {
            return values[index];
        }

        public void setValue(int index, float value) {
            values[index] = finite(value, parameters().get(index).defaultValue);
        }

        public void resetParameters() {
            List<Parameter> controls = parameters();
            for (int index = 0; index < values.length; index++) {
                values[index] = controls.get(index).defaultValue;
            }
            if (type == Type.TRANSFORM) {
                scale = scaleX = scaleY = sampling = 1f;
                rotation = offsetX = offsetY = 0f;
                pivotX = pivotY = .5f;
                transformOrder = translateUnit = pivotUnit = growPixels = 0f;
                transformExtend = backgroundR = backgroundG = backgroundB = backgroundA = 0f;
            }
            for (int index = 0; index < common.length; index++) {
                common[index] = COMMON.get(index).defaultValue;
            }
            expressions.clear();
            bindingAdjustments.clear();
        }

        public String binding(int index) { return expressions.get(index); }

        public Map<Integer, String> bindings() { return Collections.unmodifiableMap(expressions); }

        boolean setBinding(int index, String expression) {
            if (!supportsBinding(index)) return false;
            if (expression == null || expression.trim().isEmpty()) expressions.remove(index);
            else expressions.put(index, expression.trim());
            return true;
        }

        public boolean supportsBinding(int index) {
            return type != Type.SCREEN_OUT && index >= 0 && index < (type == Type.TRANSFORM ? 18 : values.length);
        }

        public float bindingGain(int index) {
            BindingAdjustment adjustment = bindingAdjustments.get(index);
            return adjustment == null ? 1f : adjustment.gain;
        }

        public float bindingOffset(int index) {
            BindingAdjustment adjustment = bindingAdjustments.get(index);
            return adjustment == null ? 0f : adjustment.offset;
        }

        public boolean setBindingGain(int index, float gain) {
            return setBindingAdjustment(index, gain, bindingOffset(index));
        }

        public boolean setBindingOffset(int index, float offset) {
            return setBindingAdjustment(index, bindingGain(index), offset);
        }

        private boolean setBindingAdjustment(int index, float gain, float offset) {
            if (!supportsBinding(index) || !Float.isFinite(gain) || !Float.isFinite(offset)) return false;
            if (gain == 1f && Float.compare(offset, 0f) == 0) {
                bindingAdjustments.remove(index);
            } else {
                bindingAdjustments.put(index, new BindingAdjustment(gain, offset));
            }
            return true;
        }

        float common(int index) { return common[index]; }

        void setCommon(int index, float value) { common[index] = finite(value, COMMON.get(index).defaultValue); }

        float[] copyCommon() { return common.clone(); }

        boolean hasCommon() {
            for (int i = 0; i < common.length; i++) {
                if (common[i] != COMMON.get(i).defaultValue) return true;
            }
            return false;
        }

        private boolean hasEditedParameters() {
            for (int index = 0; index < values.length; index++) {
                if (values[index] != parameters().get(index).defaultValue) return true;
            }
            return false;
        }
    }

    public static final class Step {
        private static final double MAX_TRANSLATION = Float.MAX_VALUE / 8d;

        public final Type type;
        private final float[] values;
        private final NodePlugin plugin;

        Step(Node node) {
            type = node.type;
            plugin = node.plugin;
            values = type == Type.TRANSFORM
                    ? new float[]{finite(node.scale, 1f), finite(node.rotation, 0f),
                        finite(node.offsetX, 0f), finite(node.offsetY, 0f),
                        finite(node.scaleX, 1f), finite(node.scaleY, 1f),
                        finite(node.pivotX, .5f), finite(node.pivotY, .5f), finite(node.sampling, 1f),
                        finite(node.transformOrder, 0f), finite(node.translateUnit, 0f),
                        finite(node.pivotUnit, 0f), finite(node.growPixels, 0f), finite(node.transformExtend, 0f),
                        finite(node.backgroundR, 0f), finite(node.backgroundG, 0f),
                        finite(node.backgroundB, 0f), finite(node.backgroundA, 0f)}
                    : node.values.clone();
        }

        private Step(Type type, float[] values, NodePlugin plugin) {
            this.type = type;
            this.values = values.clone();
            this.plugin = plugin;
        }

        public int valueCount() { return values.length; }

        public NodePlugin plugin() { return plugin; }

        Step withValues(float[] changed) { return new Step(type, changed, plugin); }

        public float value(int index) {
            return values[index];
        }

        // Limits used by the renderers for allocation, divisors and color conversion.
        public float safeValue(int index) {
            float value = value(index);
            switch (type) {
                case TRANSFORM:
                    return index == 1 ? value % 360f : value;
                case PLUGIN:
                    switch (plugin.uniformType(index)) {
                        case CHOICE: return limit(Math.round(value), 0f, plugin.parameters().get(index).max);
                        case BOOL: return value >= .5f ? 1f : 0f;
                        case INT: return Math.round(limit(value, -1000000f, 1000000f));
                        default: return limit(value, -1000000f, 1000000f);
                    }
                case BLOB_TRACK:
                    return safeBlobValue(index, value);
                case BLUR:
                    if (index == 0) return limit(value, 0f, 1280f);
                    if (index == 1) return value < 0f ? -1f : limit(value, 0f, 1280f);
                    return limit(value, 0f, index == 2 ? 2f : 3f);
                case PIXELATE:
                    if (index == 0) return limit(value, 1f, 2560f);
                    if (index == 1) return value < 0f ? -1f : limit(value, 1f, 2560f);
                    return limit(value, 0f, 1f);
                case TEXTURE_3D:
                    if (index == 0 || index == 6) return limit(value, 1f, 120f);
                    return limit(value, 0f, index == 3 ? 2f : 1f);
                case MIRROR:
                    if (index < 2) return value >= .5f ? 1f : 0f;
                    if (index == 4) return value % 360f;
                    if (index == 5) return limit(value, 0f, 3f);
                    return limit(value, -65536f, 65536f);
                case HSV_ADJUST:
                    return index == 0 ? value % 360f : limit(value, -65536f, 65536f);
                case LEVEL:
                    if (index == 2) {
                        return limit(value, .001f, 1000000f);
                    }
                    return limit(value, index == 3 ? 0f : -65536f, 65536f);
                case CHROMA_KEY:
                    return limit(value, index == 4 ? 0f : -65536f, 65536f);
                case INVERT:
                case EDGE_DETECT:
                    return limit(value, -65536f, 65536f);
                default:
                    return value;
            }
        }

        private static float safeBlobValue(int index, float value) {
            switch (index) {
                case 1:
                    return limit(value, 0f, 2f);
                case 2:
                case 3:
                case 4:
                case 8:
                    return limit(value, 0f, 4096f);
                case 5:
                case 6:
                case 7:
                case 9:
                    return limit(value, 0f, 1f);
                default:
                    return value;
            }
        }

        private static float limit(float value, float min, float max) {
            return Math.max(min, Math.min(max, value));
        }

        public Matrix matrix(float frameWidth, float frameHeight) {
            Matrix matrix = new Matrix();
            appendMatrix(matrix, frameWidth, frameHeight);
            return matrix;
        }

        private void appendMatrix(Matrix matrix, float frameWidth, float frameHeight) {
            if (type != Type.TRANSFORM) return;
            String order = switch (Math.round(values[9])) {
                case 1 -> "STR";
                case 2 -> "RST";
                case 3 -> "RTS";
                case 4 -> "TSR";
                case 5 -> "TRS";
                default -> "SRT";
            };
            boolean pivotPixels = values[11] >= .5f;
            float centerX = translation((double) values[6] * (pivotPixels ? 1 : frameWidth));
            float centerY = translation((double) values[7] * (pivotPixels ? 1 : frameHeight));
            boolean translatePixels = values[10] >= .5f;
            double grow = values[12];
            float scaleX = translation((double) values[0] * values[4] + grow / Math.max(1f, frameWidth));
            float scaleY = translation((double) values[0] * values[5] + grow / Math.max(1f, frameHeight));
            for (int index = 0; index < order.length(); index++) {
                switch (order.charAt(index)) {
                    case 'S' -> appendScale(matrix, scaleX, scaleY, centerX, centerY);
                    case 'R' -> matrix.postRotate(safeValue(1), centerX, centerY);
                    case 'T' -> matrix.postTranslate(translation((double) values[2] * (translatePixels ? 1 : frameWidth)),
                            translation((double) values[3] * (translatePixels ? 1 : frameHeight)));
                    default -> throw new AssertionError(order);
                }
            }
        }

        private static void appendScale(Matrix matrix, float scaleX, float scaleY, float centerX, float centerY) {
            double pivotX = (1d - scaleX) * centerX;
            double pivotY = (1d - scaleY) * centerY;
            if (Math.abs(pivotX) <= MAX_TRANSLATION && Math.abs(pivotY) <= MAX_TRANSLATION) {
                matrix.postScale(scaleX, scaleY, centerX, centerY);
            } else {
                matrix.postScale(scaleX, scaleY);
                matrix.postTranslate(translation(pivotX), translation(pivotY));
            }
        }

        private static float translation(double pixels) {
            return (float) Math.max(-MAX_TRANSLATION, Math.min(MAX_TRANSLATION, pixels));
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Step)) {
                return false;
            }
            Step step = (Step) other;
            return type == step.type && Objects.equals(plugin, step.plugin) && Arrays.equals(values, step.values);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, plugin, Arrays.hashCode(values));
        }
    }

    public static final class RenderPlan {
        public final String uri;
        public final String label;
        public final Type sourceType;
        private final List<Step> steps;
        private final boolean hasEffects;
        final TopProgram program;

        private RenderPlan(String uri, String label, Type sourceType, List<Step> steps) {
            this(uri, label, sourceType, steps, null);
        }

        private RenderPlan(String uri, String label, Type sourceType, List<Step> steps, TopProgram program) {
            this.uri = uri;
            this.label = label;
            this.program = program;
            this.sourceType = sourceType;
            this.steps = Collections.unmodifiableList(steps);
            hasEffects = program != null || steps.stream().anyMatch(step -> step.type != Type.TRANSFORM && step.type.isEffect())
                    || steps.stream().filter(step -> step.type == Type.TRANSFORM).limit(2).count() == 2;
        }

        public List<Step> steps() {
            return steps;
        }

        public boolean available() { return uri != null || program != null; }

        public boolean hasEffects() {
            return hasEffects;
        }

        // Maps preview-local pixels, with scale and rotation centered on the viewport.
        public Matrix matrix(float frameWidth, float frameHeight) {
            Matrix matrix = new Matrix();
            for (Step step : steps) {
                step.appendMatrix(matrix, frameWidth, frameHeight);
            }
            return matrix;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof RenderPlan)) {
                return false;
            }
            RenderPlan plan = (RenderPlan) other;
            return Objects.equals(uri, plan.uri)
                    && Objects.equals(label, plan.label)
                    && sourceType == plan.sourceType
                    && steps.equals(plan.steps) && Objects.equals(program, plan.program);
        }

        @Override
        public int hashCode() {
            return Objects.hash(uri, label, sourceType, steps, program);
        }
    }

    private static final RenderPlan EMPTY_PLAN = new RenderPlan(null, null, null, Collections.emptyList());

    private final Map<String, Node> nodesById = new LinkedHashMap<>();
    private final Map<String, Node> nodesByName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final List<Node> nodes = new ArrayList<>();
    private final List<Node> nodeView = Collections.unmodifiableList(nodes);
    private String outputId;
    private String audioOutputId;
    private String previewId;

    public static GraphDocument starter() {
        GraphDocument document = new GraphDocument();
        Node video = document.add(Type.VIDEO, 40f, 90f);
        Node transform = document.add(Type.TRANSFORM, 260f, 120f);
        Node output = document.add(Type.OUTPUT, 480f, 90f);
        document.connect(video.id, transform.id);
        document.connect(transform.id, output.id);
        return document;
    }

    public List<Node> nodes() {
        return nodeView;
    }

    public Node find(String id) {
        return nodesById.get(id);
    }

    public Node findByName(String name) {
        return name == null ? null : nodesByName.get(name.trim());
    }

    public Node add(Type type, float x, float y) {
        if (type == Type.PLUGIN) throw new IllegalArgumentException("Нужно описание плагина");
        Node node = new Node(UUID.randomUUID().toString(), type, x, y);
        return addNamedNode(node);
    }

    public Node addPlugin(NodePlugin plugin, float x, float y) {
        Objects.requireNonNull(plugin);
        Node node = new Node(UUID.randomUUID().toString(), Type.PLUGIN, x, y, plugin);
        return addNamedNode(node);
    }

    private Node addNamedNode(Node node) {
        insert(node);
        assignDefaultName(node);
        return node;
    }

    private void insert(Node node) {
        nodesById.put(node.id, node);
        nodes.add(node);
        if (outputId == null && node.type == Type.OUTPUT) {
            outputId = node.id;
        }
        if (audioOutputId == null && node.type == Type.AUDIO_OUT) {
            audioOutputId = node.id;
        }
    }

    private void assignDefaultName(Node node) {
        String prefix = node.plugin == null ? node.type.namePrefix : node.plugin.name();
        int suffix = 1;
        String candidate = prefix + suffix;
        while (nodesByName.containsKey(candidate)) {
            candidate = prefix + ++suffix;
        }
        setName(node, candidate);
    }

    private void setName(Node node, String name) {
        if (node.name != null) {
            nodesByName.remove(node.name);
        }
        node.name = name;
        nodesByName.put(name, node);
    }

    public String renameError(String id, String name) {
        Node node = find(id);
        if (node == null) {
            return "Нода не найдена";
        }
        if (name == null || name.trim().isEmpty()) {
            return "Введи имя ноды";
        }
        Node owningName = findByName(name);
        if (owningName != null && owningName != node) {
            return "Это имя уже используется";
        }
        return null;
    }

    public boolean renameNode(String id, String name) {
        if (renameError(id, name) != null) {
            return false;
        }
        Node node = find(id);
        String previous = node.name;
        String replacement = name.trim();
        setName(node, replacement);
        if (previous != null && !previous.equals(replacement)) {
            for (Node target : nodes) {
                for (Map.Entry<Integer, String> expression : target.expressions.entrySet()) {
                    expression.setValue(ChannelExpression.parse(expression.getValue())
                            .replacingNode(previous, replacement));
                }
            }
        }
        return true;
    }

    public boolean remove(String id) {
        Node removed = nodesById.remove(id);
        if (removed == null) {
            return false;
        }
        nodesByName.remove(removed.name);
        nodes.remove(removed);
        if (id.equals(previewId)) {
            previewId = null;
        }
        if (id.equals(outputId)) {
            outputId = null;
        }
        boolean replaceAudioOutput = id.equals(audioOutputId);
        if (replaceAudioOutput) audioOutputId = null;
        for (Node candidate : nodes) {
            for (int port = 0; port < candidate.inputCount(); port++) {
                if (id.equals(candidate.input(port))) candidate.setInput(port, null);
            }
            if (id.equals(candidate.referenceId)) candidate.referenceId = null;
            if (outputId == null && candidate.type == Type.OUTPUT) {
                outputId = candidate.id;
            }
            if (replaceAudioOutput && audioOutputId == null && candidate.type == Type.AUDIO_OUT) {
                audioOutputId = candidate.id;
            }
        }
        return true;
    }

    public String connectionError(String sourceId, String targetId) {
        return connectionError(sourceId, targetId, 0);
    }

    public String connectionError(String sourceId, String targetId, int port) {
        Node source = find(sourceId);
        Node target = find(targetId);
        if (source == null || target == null || !source.hasOutput() || port < 0 || port >= target.inputCount()) {
            return "Соедини выход одной ноды со входом другой";
        }
        if ((source.type.category() == Category.TOP) != (target.type.category() == Category.TOP)) {
            return "Числовой канал подключается к параметру через формулу";
        }
        return depends(source, target, new HashSet<>()) ? "Связь образует цикл" : null;
    }

    private boolean depends(Node from, Node target, Set<String> visited) {
        if (from == null || !visited.add(from.id)) return false;
        if (from == target) return true;
        if (from.type != Type.FEEDBACK && depends(find(from.referenceId), target, visited)) return true;
        for (String binding : from.expressions.values()) {
            for (ChannelExpression.Reference reference : ChannelExpression.parse(binding).references()) {
                if (depends(findByName(reference.node), target, visited)) return true;
            }
        }
        for (int port = 0; port < from.inputCount(); port++) {
            if (depends(find(from.input(port)), target, visited)) return true;
        }
        return false;
    }

    public boolean setBinding(String targetId, int index, String expression) {
        Node target = find(targetId);
        if (target == null) return false;
        if (expression == null || expression.trim().isEmpty()) return target.setBinding(index, null);
        try {
            for (ChannelExpression.Reference reference : ChannelExpression.parse(expression).references()) {
                Node source = findByName(reference.node);
                if (source != null && !canBindFrom(target, source)) return false;
            }
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        return target.setBinding(index, expression);
    }

    public boolean canBindFrom(String targetId, String sourceId) {
        return canBindFrom(find(targetId), find(sourceId));
    }

    private boolean canBindFrom(Node target, Node source) {
        return target != null && source != null && source.hasOutput()
                && source.type.category() != Category.TOP && !depends(source, target, new HashSet<>());
    }

    public boolean bindParameter(String targetId, int index, String sourceId, String channel) {
        Node source = find(sourceId);
        if (source == null || source.type.channelIndex(channel) < 0) return false;
        return setBinding(targetId, index,
                "op('" + quoteReference(source.name()) + "')['" + quoteReference(channel.trim()) + "']");
    }

    private static String quoteReference(String text) {
        return text.replace("\\", "\\\\").replace("'", "\\'");
    }

    public boolean setReference(String nodeId, String sourceName) {
        Node node = find(nodeId);
        if (node == null || (node.type != Type.SELECT && node.type != Type.FEEDBACK)) return false;
        Node source = findByName(sourceName);
        if (source == null && sourceName != null && !sourceName.trim().isEmpty()) return false;
        if (source != null && (source.type.category() != Category.TOP || source == node
                || node.type == Type.SELECT && depends(source, node, new HashSet<>()))) return false;
        node.referenceId = source == null ? null : source.id;
        return true;
    }

    public boolean connect(String sourceId, String targetId) {
        return connect(sourceId, targetId, 0);
    }

    public boolean connect(String sourceId, String targetId, int port) {
        if (connectionError(sourceId, targetId, port) != null) return false;
        find(targetId).setInput(port, sourceId);
        return true;
    }

    public boolean disconnect(String targetId) {
        return disconnect(targetId, 0);
    }

    public boolean disconnect(String targetId, int port) {
        Node target = find(targetId);
        if (target == null || port < 0 || port >= target.inputCount() || target.input(port) == null) return false;
        target.setInput(port, null);
        return true;
    }

    public String outputId() {
        return outputId;
    }

    public boolean setOutput(String id) {
        Node node = find(id);
        if (node == null || node.type != Type.OUTPUT) {
            return false;
        }
        outputId = node.id;
        return true;
    }

    public String audioOutputId() { return audioOutputId; }

    public boolean setAudioOutput(String id) {
        Node node = find(id);
        if (id != null && (node == null || node.type != Type.AUDIO_OUT)) return false;
        audioOutputId = id;
        return true;
    }

    public AudioRoute resolveAudioRoute() {
        Node output = find(audioOutputId);
        if (output != null) {
            Node file = audioFileBehind(find(output.input(0)));
            if (file != null) return audioRoute(file, output.value(0), output.value(1) >= .5f || output.value(2) < .5f);
        }
        Node preview = find(previewId());
        if (preview == null || (preview.type != Type.AUDIO_FILE && preview.type != Type.AUDIO_ANALYZE
                && preview.type != Type.AUDIO_NULL)) return null;
        Node file = audioFileBehind(preview);
        return file == null ? null : audioRoute(file, 1f, false);
    }

    private Node audioFileBehind(Node input) {
        Set<String> visited = new HashSet<>();
        for (Node source = input; source != null && visited.add(source.id); source = find(source.input(0))) {
            if (source.type == Type.AUDIO_FILE) {
                return source.uri == null || source.uri.isEmpty() ? null : source;
            }
            if (source.type != Type.AUDIO_ANALYZE && source.type != Type.MATH_NULL
                    && source.type != Type.AUDIO_NULL) return null;
        }
        return null;
    }

    private static AudioRoute audioRoute(Node file, float outputGain, boolean muted) {
        double volume = (double) Math.max(0f, file.value(0)) * Math.max(0f, outputGain);
        return new AudioRoute(file.uri, (float) Math.min(1d, volume), muted || file.value(2) < .5f,
                clipAudioSpeed(file.value(1)));
    }

    static float clipAudioSpeed(float speed) { return Math.max(.05f, Math.min(8f, speed)); }

    public String previewId() {
        return previewId == null ? outputId : previewId;
    }

    public String previewName() {
        Node node = find(previewId());
        return node == null ? null : node.name;
    }

    public boolean setPreview(String id) {
        if (id != null && find(id) == null) {
            return false;
        }
        previewId = id;
        return true;
    }

    public boolean setPreviewByName(String name) {
        Node node = findByName(name);
        return node != null && setPreview(node.id);
    }

    public RenderPlan resolvePreview() {
        return resolve(previewId());
    }

    public RenderPlan resolve() {
        return resolve(outputId);
    }

    public RenderPlan resolveByName(String name) {
        Node node = findByName(name);
        return node == null ? EMPTY_PLAN : resolve(node.id);
    }

    public RenderPlan resolve(String id) {
        List<Step> steps = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (Node node = find(id); node != null && visited.add(node.id); node = find(node.inputId)) {
            boolean needsSourceProcessing = node.type.isSource() && node.hasEditedParameters();
            boolean needsTextureSampling = node.type == Type.TRANSFORM
                    && (node.sampling < .5f || node.transformExtend >= .5f || node.backgroundA > 0f
                    || node.translateUnit >= .5f || node.pivotUnit >= .5f || node.growPixels != 0f);
            if (node.type.advanced() || node.hasCommon() || !node.expressions.isEmpty()
                    || needsSourceProcessing || needsTextureSampling) {
                TopProgram program = TopProgram.compile(this, id);
                if (program == null) {
                    return EMPTY_PLAN;
                }
                return new RenderPlan(program.firstVideo, null, program.firstVideo == null ? Type.IMAGE : Type.VIDEO,
                        Collections.emptyList(), program);
            }
            if (node.type.isSource()) {
                if (node.uri == null || node.uri.isEmpty()) {
                    return EMPTY_PLAN;
                }
                Collections.reverse(steps);
                return new RenderPlan(node.uri, node.label, node.type, steps);
            }
            if (node.type.isEffect()) {
                steps.add(new Step(node));
            }
        }
        return EMPTY_PLAN;
    }

    public String toJson() {
        try {
            JSONObject document = new JSONObject();
            document.put("version", 9);
            document.put("outputId", outputId);
            document.put("audioOutputId", audioOutputId == null ? JSONObject.NULL : audioOutputId);
            document.put("previewId", previewId);
            JSONArray savedNodes = new JSONArray();
            for (Node node : nodes) {
                JSONObject saved = new JSONObject();
                saved.put("id", node.id);
                saved.put("type", node.type.name());
                saved.put("name", node.name);
                saved.put("x", jsonNumber(finite(node.x, 0f)));
                saved.put("y", jsonNumber(finite(node.y, 0f)));
                saved.put("uri", node.uri);
                saved.put("label", node.label);
                saved.put("inputId", node.inputId);
                if (node.extraInputs.length > 0) {
                    JSONArray extra = new JSONArray();
                    for (String input : node.extraInputs) extra.put(input);
                    saved.put("extraInputs", extra);
                }
                saved.put("referenceId", node.referenceId);
                if (!node.expressions.isEmpty()) {
                    JSONObject bindings = new JSONObject();
                    for (Map.Entry<Integer, String> binding : node.expressions.entrySet()) {
                        bindings.put(Integer.toString(binding.getKey()), binding.getValue());
                    }
                    saved.put("bindings", bindings);
                }
                if (!node.bindingAdjustments.isEmpty()) {
                    JSONObject adjustments = new JSONObject();
                    for (Map.Entry<Integer, BindingAdjustment> entry : node.bindingAdjustments.entrySet()) {
                        BindingAdjustment adjustment = entry.getValue();
                        JSONArray values = new JSONArray();
                        values.put(jsonNumber(adjustment.gain));
                        values.put(jsonNumber(adjustment.offset));
                        adjustments.put(Integer.toString(entry.getKey()), values);
                    }
                    saved.put("bindingAdjustments", adjustments);
                }
                if (node.plugin != null) {
                    saved.put("plugin", node.plugin.toJson());
                    if (!Objects.equals(node.text, node.plugin.fragment())) saved.put("text", node.text);
                } else if (node.type == Type.GLSL || node.type == Type.TEXT) {
                    saved.put("text", node.text);
                }
                if (node.hasCommon()) {
                    JSONArray common = new JSONArray();
                    for (float value : node.common) common.put(jsonNumber(value));
                    saved.put("common", common);
                }
                if (node.type == Type.TRANSFORM) {
                    saved.put("scale", jsonNumber(finite(node.scale, 1f)));
                    saved.put("rotation", jsonNumber(finite(node.rotation, 0f)));
                    saved.put("offsetX", jsonNumber(finite(node.offsetX, 0f)));
                    saved.put("offsetY", jsonNumber(finite(node.offsetY, 0f)));
                    saved.put("scaleX", jsonNumber(finite(node.scaleX, 1f)));
                    saved.put("scaleY", jsonNumber(finite(node.scaleY, 1f)));
                    saved.put("pivotX", jsonNumber(finite(node.pivotX, .5f)));
                    saved.put("pivotY", jsonNumber(finite(node.pivotY, .5f)));
                    saved.put("sampling", jsonNumber(finite(node.sampling, 1f)));
                    saved.put("transformOrder", jsonNumber(finite(node.transformOrder, 0f)));
                    saved.put("translateUnit", jsonNumber(finite(node.translateUnit, 0f)));
                    saved.put("pivotUnit", jsonNumber(finite(node.pivotUnit, 0f)));
                    saved.put("growPixels", jsonNumber(finite(node.growPixels, 0f)));
                    saved.put("transformExtend", jsonNumber(finite(node.transformExtend, 0f)));
                    saved.put("backgroundR", jsonNumber(finite(node.backgroundR, 0f)));
                    saved.put("backgroundG", jsonNumber(finite(node.backgroundG, 0f)));
                    saved.put("backgroundB", jsonNumber(finite(node.backgroundB, 0f)));
                    saved.put("backgroundA", jsonNumber(finite(node.backgroundA, 0f)));
                }
                if (node.type.isEffect() && node.type != Type.TRANSFORM || node.type.isSource() && node.hasEditedParameters()) {
                    JSONArray values = new JSONArray();
                    for (float value : node.values) {
                        values.put(jsonNumber(value));
                    }
                    saved.put("values", values);
                }
                savedNodes.put(saved);
            }
            document.put("nodes", savedNodes);
            return document.toString();
        } catch (JSONException exception) {
            throw new IllegalStateException("Could not serialize graph", exception);
        }
    }

    public static GraphDocument fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return starter();
        }
        try {
            JSONObject saved = new JSONObject(json);
            int graphVersion = saved.optInt("version", 0);
            JSONArray savedNodes = saved.getJSONArray("nodes");
            GraphDocument document = new GraphDocument();
            Map<String, JSONObject> inputs = new LinkedHashMap<>();
            for (int index = 0; index < savedNodes.length(); index++) {
                JSONObject record = savedNodes.optJSONObject(index);
                if (record == null) {
                    continue;
                }
                String id = text(record, "id");
                Type type = readType(record);
                if (id == null || type == null || document.find(id) != null) {
                    continue;
                }
                NodePlugin plugin = null;
                if (type == Type.PLUGIN) {
                    try {
                        plugin = NodePlugin.fromJson(record.optJSONObject("plugin"));
                    } catch (JSONException | IllegalArgumentException malformedPlugin) {
                        continue;
                    }
                }
                Node node = new Node(id, type, number(record, "x", 0f), number(record, "y", 0f), plugin);
                if (graphVersion < 9) applyLegacyDefaults(node);
                if (type.isMediaFile()) {
                    node.uri = text(record, "uri");
                    node.label = text(record, "label");
                }
                if (type == Type.TRANSFORM) {
                    node.scale = number(record, "scale", 1f);
                    node.rotation = number(record, "rotation", 0f);
                    node.offsetX = number(record, "offsetX", 0f);
                    node.offsetY = number(record, "offsetY", 0f);
                    node.scaleX = number(record, "scaleX", 1f);
                    node.scaleY = number(record, "scaleY", 1f);
                    node.pivotX = number(record, "pivotX", .5f);
                    node.pivotY = number(record, "pivotY", .5f);
                    node.sampling = number(record, "sampling", 1f);
                    node.transformOrder = number(record, "transformOrder", 0f);
                    node.translateUnit = number(record, "translateUnit", 0f);
                    node.pivotUnit = number(record, "pivotUnit", 0f);
                    node.growPixels = number(record, "growPixels", 0f);
                    node.transformExtend = number(record, "transformExtend", 0f);
                    node.backgroundR = number(record, "backgroundR", 0f);
                    node.backgroundG = number(record, "backgroundG", 0f);
                    node.backgroundB = number(record, "backgroundB", 0f);
                    node.backgroundA = number(record, "backgroundA", 0f);
                }
                JSONArray savedValues = record.optJSONArray("values");
                JSONArray savedCommon = record.optJSONArray("common");
                if (savedCommon != null) {
                    for (int parameterIndex = 0; parameterIndex < node.common.length; parameterIndex++) {
                        node.setCommon(parameterIndex, (float) savedCommon.optDouble(parameterIndex,
                                node.common(parameterIndex)));
                    }
                }
                if (savedValues != null && (type.isEffect() || type.isSource())) {
                    for (int parameterIndex = 0; parameterIndex < node.values.length; parameterIndex++) {
                        float value = (float) savedValues.optDouble(parameterIndex, node.value(parameterIndex));
                        node.setValue(parameterIndex, value);
                    }
                }
                JSONObject adjustments = record.optJSONObject("bindingAdjustments");
                if (adjustments != null) {
                    java.util.Iterator<String> keys = adjustments.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        JSONArray pair = adjustments.optJSONArray(key);
                        if (pair == null) continue;
                        try {
                            node.setBindingAdjustment(Integer.parseInt(key),
                                    finite((float) pair.optDouble(0, 1f), 1f),
                                    finite((float) pair.optDouble(1, 0f), 0f));
                        } catch (NumberFormatException ignored) { }
                    }
                }
                document.insert(node);
                String name = text(record, "name");
                if (name != null) {
                    document.renameNode(id, name);
                }
                if ((type == Type.GLSL || type == Type.TEXT || type == Type.PLUGIN) && record.has("text")) {
                    node.text = record.optString("text", node.text);
                }
                inputs.put(id, record);
            }
            if (savedNodes.length() > 0 && document.nodes.isEmpty()) {
                return starter();
            }
            for (Node node : document.nodes) {
                if (node.name == null) {
                    document.assignDefaultName(node);
                }
            }
            for (Map.Entry<String, JSONObject> entry : inputs.entrySet()) {
                Node node = document.find(entry.getKey());
                JSONObject record = entry.getValue();
                if (node.hasInput()) document.connect(text(record, "inputId"), node.id);
                JSONArray extra = record.optJSONArray("extraInputs");
                for (int port = 1; extra != null && port < node.inputCount(); port++) {
                    Object value = extra.opt(port - 1);
                    if (value instanceof String) document.connect((String) value, node.id, port);
                }
                Node reference = document.find(text(record, "referenceId"));
                if (reference != null) document.setReference(node.id, reference.name());
            }
            for (Map.Entry<String, JSONObject> entry : inputs.entrySet()) {
                JSONObject formulas = entry.getValue().optJSONObject("bindings");
                if (formulas == null) continue;
                java.util.Iterator<String> keys = formulas.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    try {
                        document.setBinding(entry.getKey(), Integer.parseInt(key), formulas.optString(key, ""));
                    } catch (NumberFormatException ignored) { }
                }
            }
            document.setOutput(text(saved, "outputId"));
            if (saved.has("audioOutputId")) document.setAudioOutput(text(saved, "audioOutputId"));
            document.setPreview(text(saved, "previewId"));
            return document;
        } catch (JSONException exception) {
            return starter();
        }
    }

    private static void applyLegacyDefaults(Node node) {
        switch (node.type) {
            case COMPOSITE:
                node.setValue(4, 1f);
                node.setValue(12, 1f);
                break;
            case CROP:
                for (int index = 0; index < 4; index++) node.setValue(index, .1f);
                break;
            case FLIP:
                node.setValue(1, 1f);
                break;
            case CORNER_PIN:
                node.setValue(0, .08f);
                node.setValue(1, .06f);
                node.setValue(2, .92f);
                node.setValue(3, .02f);
                node.setValue(5, .95f);
                break;
            case LENS_DISTORT:
                node.setValue(0, .25f);
                break;
            case MATTE:
            case LOOKUP:
                node.setValue(0, 0f);
                break;
            case RGB_KEY:
                node.setValue(7, 0f);
                break;
            case BLOOM:
                node.setValue(8, 1f);
                break;
            default:
                break;
        }
    }

    private static Type readType(JSONObject record) {
        String type = text(record, "type");
        if (type != null) {
            try {
                return Type.valueOf(type);
            } catch (IllegalArgumentException ignored) {
                // A saved project may contain node types added in a newer version.
            }
        }
        return null;
    }

    private static String text(JSONObject record, String key) {
        Object value = record.opt(key);
        return value instanceof String && !((String) value).trim().isEmpty() ? (String) value : null;
    }

    private static float number(JSONObject record, String key, float fallback) {
        return finite((float) record.optDouble(key, fallback), fallback);
    }

    private static Object jsonNumber(float value) {
        // Android's JSON parser reads the numeric token -0 as integer zero.
        return Float.compare(value, -0f) == 0 ? "-0.0" : (double) value;
    }

    private static float finite(float value, float fallback) {
        return Float.isNaN(value) || Float.isInfinite(value) ? fallback : value;
    }
}
