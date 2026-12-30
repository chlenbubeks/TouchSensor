package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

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
import java.util.TreeSet;
import java.util.UUID;

public final class GraphDocument {
    private static final float MAX_NODE_COORDINATE = 1_000_000f;

    public static final class Parameter {
        public final String label;
        public final float defaultValue;
        public final float min;
        public final float max;
        public final float step;
        public final String[] choices;
        private final String englishLabel;
        private final String[] englishChoices;

        Parameter(String label, float defaultValue, float min, float max, float step) {
            this(label, label, defaultValue, min, max, step);
        }

        Parameter(String label, String englishLabel, float defaultValue, float min, float max, float step) {
            this.label = label;
            this.englishLabel = englishLabel;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
            this.step = step;
            choices = new String[0];
            englishChoices = choices;
        }

        Parameter(String label, int defaultValue, String[] choices) {
            this(label, label, defaultValue, choices);
        }

        Parameter(String label, String englishLabel, int defaultValue, String[] choices) {
            this(label, englishLabel, defaultValue, choices, isOffOn(choices));
        }

        private Parameter(String label, String englishLabel, int defaultValue, String[] choices,
                          boolean localizeChoices) {
            this.label = label;
            this.englishLabel = englishLabel;
            this.defaultValue = defaultValue;
            this.min = 0;
            this.max = choices.length - 1;
            this.step = 1;
            this.choices = choices;
            if (localizeChoices) {
                englishChoices = Arrays.stream(choices).map(Parameter::englishChoice).toArray(String[]::new);
            } else {
                englishChoices = choices;
            }
        }

        private Parameter(String ru, String en, String[] ruItems, String[] enItems) {
            label = ru;
            englishLabel = en;
            choices = ruItems;
            englishChoices = enItems;
            defaultValue = 0;
            min = 0;
            max = choices.length - 1;
            step = 1;
        }

        public String label() { return tr(englishLabel, label); }

        public String[] choices() { return AppLanguage.isRussian() ? choices : englishChoices; }

        public boolean isToggle() { return isOffOn(choices); }

        private static boolean isOffOn(String[] values) {
            return values.length == 2 && "Выкл.".equals(values[0]) && "Вкл.".equals(values[1]);
        }

        private static String englishChoice(String choice) {
            return switch (choice) {
                case "Выкл." -> "Off";
                case "Вкл." -> "On";
                case "Нет" -> "No";
                case "Да" -> "Yes";
                case "Светлое позже" -> "Bright delays more";
                case "Тёмное позже" -> "Dark delays more";
                case "Обрезать" -> "Crop";
                case "Оставить холст" -> "Keep canvas";
                case "Маска" -> "Mask";
                case "Инвертированная маска" -> "Inverted mask";
                case "RGB отдельно" -> "Separate RGB";
                case "RGBA отдельно" -> "Separate RGBA";
                case "Направление в цвете" -> "Color-coded direction";
                case "Задняя" -> "Rear";
                case "Передняя" -> "Front";
                case "До ближайшего" -> "Nearest";
                case "Вниз" -> "Floor";
                case "Вверх" -> "Ceil";
                case "A И B" -> "A AND B";
                case "A ИЛИ B" -> "A OR B";
                case "A ИСКЛ. ИЛИ B" -> "A XOR B";
                case "НЕ (A И B)" -> "NOT (A AND B)";
                case "НЕ (A ИЛИ B)" -> "NOT (A OR B)";
                case "НЕ A" -> "NOT A";
                case "Радианы" -> "Radians";
                case "Градусы" -> "Degrees";
                case "Как есть" -> "Keep";
                case "Минимум в ноль" -> "Minimum to zero";
                case "Центр в ноль" -> "Center to zero";
                case "Максимум в ноль" -> "Maximum to zero";
                case "Перспектива" -> "Perspective";
                case "Ортографическая" -> "Orthographic";
                case "С освещением" -> "Shaded";
                case "Каркас" -> "Wireframe";
                case "Удержание" -> "Hold";
                case "Прозрачность" -> "Transparent";
                case "Ускорение" -> "Ease in";
                case "Замедление" -> "Ease out";
                case "Вписать" -> "Fit";
                case "Заполнить" -> "Fill";
                case "Растянуть" -> "Stretch";
                case "Фрагмент" -> "Clip";
                case "Проект" -> "Project";
                case "Цикл" -> "Cycle";
                case "Туда и обратно" -> "Ping-pong";
                case "Ноль" -> "Zero";
                case "Доля кривой" -> "Fraction";
                case "Кадры от нуля" -> "Frames from zero";
                case "Секунды" -> "Seconds";
                case "Вперёд" -> "Forward";
                case "Назад" -> "Reverse";
                case "Линейно" -> "Linear";
                case "Плавно" -> "Smooth";
                case "Спад" -> "Decay";
                case "Точка" -> "Point";
                case "Кольцо" -> "Ring";
                case "Диск" -> "Disc";
                case "Линия" -> "Line";
                case "Прямоугольник" -> "Rectangle";
                case "Поток" -> "Stream";
                case "Вспышка" -> "Burst";
                case "Размыть область" -> "Region blur";
                case "Мозаика" -> "Mosaic";
                case "Закрыть цветом" -> "Cover";
                case "Затемнить фон" -> "Spotlight";
                case "Лупа" -> "Magnifier";
                case "Размыть фон" -> "Defocus background";
                case "Обводка" -> "Outline";
                case "Цвет в области" -> "Color spotlight";
                case "По направлению" -> "Directional";
                case "К центру" -> "Zoom blur";
                case "По окружности" -> "Spin blur";
                case "Полоса резкости" -> "Tilt shift";
                case "Размытая копия" -> "Blurred copy";
                case "Без фона" -> "Transparent";
                case "Цвет фона" -> "Solid color";
                case "Киноформат" -> "Cinema bars";
                case "Градиент снизу" -> "Bottom gradient";
                case "Градиент сверху" -> "Top gradient";
                default -> choice;
            };
        }
    }

    private static Parameter p(String label, float value, float min, float max, float step) {
        return new Parameter(label, value, min, max, step);
    }

    private static Parameter p(String label, String englishLabel, float value, float min, float max, float step) {
        return new Parameter(label, englishLabel, value, min, max, step);
    }

    private static Parameter c(String label, int value, String... choices) {
        return c(label, label, value, choices);
    }

    private static Parameter c(String label, String englishLabel, int value, String... choices) {
        return new Parameter(label, englishLabel, value, choices, true);
    }

    private static Parameter geoAxis(int axis) {
        return c("Ось", "Axis", axis, "X", "Y", "Z");
    }

    private static Parameter[] sequenceParameters() {
        Parameter[] controls = new Parameter[Rhythm.FIRST_STEP + Rhythm.STEPS];
        controls[0] = p("Число шагов", "Step count", 16, 1, Rhythm.STEPS, 1);
        controls[1] = p("Шагов на долю", "Steps per beat", 2, .125f, 8, .125f);
        controls[2] = p("Темп без входа, BPM", "Local tempo, BPM", 120, 20, 300, .1f);
        controls[3] = c("Направление", "Direction", 0, "Вперёд", "Назад", "Туда и обратно");
        controls[4] = c("Переход", "Transition", 0, "Удержание", "Линейно", "Плавно", "Спад");
        controls[5] = p("Длина импульса", "Gate length", .5f, 0, 1, .01f);
        controls[6] = p("Сдвиг в шагах", "Offset in steps", 0, -16, 16, .01f);
        controls[7] = p("Свинг", "Swing", 0, -.95f, .95f, .01f);
        for (int i = 0; i < Rhythm.STEPS; i++) {
            controls[Rhythm.FIRST_STEP + i] = p("Шаг " + (i + 1), "Step " + (i + 1),
                    Rhythm.preset(0, i), 0, 1, .01f);
        }
        return controls;
    }

    private static Parameter[] particleParameters() {
        return new Parameter[]{
                c("Источник", "Emitter", 1, "Точка", "Кольцо", "Диск", "Линия", "Прямоугольник"),
                p("Частиц", "Particle count", 550, 0, 4096, 1),
                p("Время жизни, с", "Lifetime, s", 2, .05f, 10, .01f),
                c("Появление", "Emission", 0, "Поток", "Вспышка"),
                p("Скорость времени", "Time scale", 1, -3, 3, .01f),
                p("Сдвиг фазы", "Phase offset", 0, -1, 1, .01f),
                p("Центр X", "Center X", .5f, 0, 1, .01f),
                p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                p("Радиус источника", "Emitter radius", .1f, 0, 1, .001f),
                p("Направление, °", "Direction, °", 0, -180, 180, 1),
                p("Разброс, °", "Spread, °", 360, 0, 360, 1),
                p("Начальная скорость", "Initial speed", .19f, -1.5f, 1.5f, .001f),
                p("Разброс скорости", "Speed variation", .55f, 0, 1, .01f),
                p("Гравитация", "Gravity", 0, -2, 2, .001f),
                p("Вращение, °/с", "Spin, °/s", 95, -360, 360, 1),
                p("Сопротивление", "Drag", .45f, 0, 6, .01f),
                p("Колебания", "Turbulence", .022f, 0, .3f, .001f),
                p("Радиус при 1080 px", "Radius at 1080 px", 3.5f, .1f, 26, .1f),
                p("Разброс размера", "Size variation", .65f, 0, 1, .01f),
                p("След, с", "Trail, s", .07f, 0, .8f, .005f),
                p("Свечение", "Glow", .65f, 0, 2, .01f),
                c("Наложение", "Blend", 0, "Add", "Over"),
                p("Непрозрачность", "Opacity", 1, 0, 1, .01f),
                p("Зерно", "Seed", 1, -1000, 1000, 1),
                p("Начало R", "Start R", .28f, 0, 1, .01f),
                p("Начало G", "Start G", 1, 0, 1, .01f),
                p("Начало B", "Start B", .87f, 0, 1, .01f),
                p("Конец R", "End R", .41f, 0, 1, .01f),
                p("Конец G", "End G", .18f, 0, 1, .01f),
                p("Конец B", "End B", 1, 0, 1, .01f),
                p("Базовая энергия", "Drive floor", .28f, 0, 2, .01f),
                p("Усиление входа", "Drive gain", 1, -5, 5, .01f)
        };
    }

    private static Parameter geoAlignment(String axis, int mode) {
        return c("Выравнивание " + axis, axis + " alignment", mode,
                "Как есть", "Минимум в ноль", "Центр в ноль", "Максимум в ноль");
    }

    private static Parameter shuffleChannel(String label, String englishLabel, int value) {
        return c(label, englishLabel, value, "In 0 R", "In 0 G", "In 0 B", "In 0 A",
                "In 1 R", "In 1 G", "In 1 B", "In 1 A", "0", "1");
    }

    private static Parameter topFit() {
        return c("Масштабирование", "Fit", 0, "Contain", "Cover", "Stretch");
    }

    private static Parameter topBoundary() {
        return c("Границы", "Extend mode", 0, "Hold", "Repeat", "Mirror", "Transparent");
    }

    private static Parameter[] blendParameters() {
        return new Parameter[]{p("Смешивание", "Mix", 1, 0, 1, .01f), topFit(),
                c("Фильтр", "Filter", 1, "Nearest", "Linear")};
    }

    private static Parameter[] channelMatrix() {
        Parameter[] parameters = new Parameter[20];
        String channels = "RGBA";
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) {
                String weight = channels.charAt(row) + " ← " + channels.charAt(column);
                parameters[row * 4 + column] = p(weight, weight, row == column ? 1 : 0, -4, 4, .01f);
            }
            String channel = Character.toString(channels.charAt(row));
            parameters[16 + row] = p("Смещение " + channel, channel + " bias", 0, -2, 2, .01f);
        }
        return parameters;
    }

    private static Parameter[] convolutionParameters() {
        Parameter[] parameters = new Parameter[12];
        for (int index = 0; index < 9; index++) {
            String label = "K" + (index / 3 + 1) + (index % 3 + 1);
            parameters[index] = p(label, label, index == 4 ? 1 : 0, -16, 16, .01f);
        }
        parameters[9] = p("Делитель", "Divisor", 1, -16, 16, .01f);
        parameters[10] = p("Смещение", "Bias", 0, -1, 1, .01f);
        parameters[11] = topBoundary();
        return parameters;
    }

    private static Parameter[] lfoParameters() {
        return new Parameter[]{c("Форма", "Shape", 0, "Sine", "Triangle", "Saw", "Square", "Ramp", "Gaussian"),
                p("Частота, Гц", "Frequency, Hz", 1, 0, 12, .01f), p("Амплитуда", "Amplitude", 1, -10, 10, .01f),
                p("Смещение", "Offset", 0, -10, 10, .01f), p("Фаза, циклы", "Phase, cycles", 0, -1, 1, .01f),
                p("Форма пика", "Peak shape", 0, -1, 1, .01f),
                c("Условие сброса", "Reset condition", 0, "Rising", "While On", "Falling", "While Off"),
                c("Сброс", "Reset", 0, "Выкл.", "Вкл.")};
    }

    static final List<Parameter> COMMON = Collections.unmodifiableList(Arrays.asList(
            c("Обход ноды", "Bypass", 0, "Выкл.", "Вкл."),
            p("Ширина выхода, px (0 = авто)", "Output width, px (0 = auto)", 0, 0, 1920, 1),
            p("Высота выхода, px (0 = авто)", "Output height, px (0 = auto)", 0, 0, 1080, 1),
            c("Подгонка выхода", "Output fit", 0, "Contain", "Cover", "Stretch"),
            c("Фильтр выхода", "Output filter", 1, "Nearest", "Linear"),
            p("Непрозрачность выхода", "Output opacity", 1, 0, 1, .01f)));

    public enum Category {
        TOP, MATH, AUDIO, GEO;

        public boolean isNumeric() { return this == MATH || this == AUDIO; }
    }

    public enum Type {
        VIDEO("Video", "Movie File In", c("Режим воспроизведения", "Playback mode", 0, "Timeline", "Sequential", "Specify Index"),
                c("Воспроизведение", "Playback", 1, "Выкл.", "Вкл."), p("Скорость", "Speed", 1, -16, 16, .01f),
                p("Позиция", "Position", 0, -1_000_000, 1_000_000, .01f), c("Единицы позиции", "Position units", 0, "Movie Frames", "Seconds", "Fraction"),
                c("Cue", 0, "Выкл.", "Вкл."), p("Cue, с", "Cue, s", 0, 0, 2_147_483, .01f),
                c("Обрезка", "Trim", 0, "Выкл.", "Вкл."), p("Начало, с", "Start, s", 0, 0, 2_147_483, .01f),
                p("Конец, с (0 = конец файла)", "End, s (0 = end of file)", 0, 0, 2_147_483, .01f),
                c("До начала", "Before start", 1, "Hold", "Cycle", "Mirror", "Zero"),
                c("После конца", "After end", 1, "Hold", "Cycle", "Mirror", "Zero"),
                c("Интерполяция кадров", "Frame interpolation", 0, "Выкл.", "Вкл."), c("Альфа в нижней половине", "Alpha in bottom half", 0, "Выкл.", "Вкл.")),
        IMAGE("Image", "Изображение", c("Альфа в нижней половине", "Alpha in bottom half", 0, "Выкл.", "Вкл.")),
        TRANSFORM("Transform", "Трансформация"),
        OUTPUT("Output", "Вывод"),
        BLOB_TRACK("BlobTrack", "Blob Track",
                p("Порог яркости", "Brightness threshold", .60f, 0f, 1f, .01f),
                p("Мин. доля площади", "Min area fraction", .004f, 0f, 1f, .001f),
                p("Толщина рамки, px", "Box width, px", 2f, 0f, 100f, .1f),
                p("Объединение при зазоре, px", "Merge within gap, px", 0f, 0f, 720f, .1f),
                p("Макс. дистанция движения, px", "Max movement, px", 154f, 0f, 1280f, .1f),
                p("Красный", "Red", .345f, 0f, 1f, .01f),
                p("Зелёный", "Green", .969f, 0f, 1f, .01f),
                p("Синий", "Blue", .682f, 0f, 1f, .01f),
                p("Отступ рамки, px", "Box padding, px", 0f, 0f, 720f, .1f),
                p("Вес новой позиции", "New position weight", .55f, 0f, 1f, .01f),
                c("Mono Source", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB", "RGBA"),
                p("Макс. доля площади", "Max area fraction", 1f, 0f, 1f, .001f),
                c("Delete Nearby Blobs", 0, "Выкл.", "Вкл."),
                p("Макс. число областей", "Max regions", 24, 1, 128, 1),
                p("Интервал трекинга, мс", "Tracking interval, ms", 66.67f, 0, 500, 1),
                p("Непрозрачность рамки", "Box opacity", 1f, 0f, 1f, .01f),
                c("Полярность", "Polarity", 0, "Bright", "Dark"), c("Показывать", "Display", 0, "Box", "Center", "Both")),
        CHROMA_KEY("ChromaKey", "Chroma Key",
                p("Красный", "Red", 0f, 0f, 1f, .01f),
                p("Зелёный", "Green", 1f, 0f, 1f, .01f),
                p("Синий", "Blue", 0f, 0f, 1f, .01f),
                p("Допуск", "Tolerance", .35f, 0f, 1f, .01f),
                p("Мягкость", "Softness", .12f, 0f, 1f, .01f), c("Метод", "Method", 0, "RGB distance", "HSV range"),
                p("Оттенок от, °", "Minimum hue, °", 80, 0, 360, 1), p("Оттенок до, °", "Maximum hue, °", 160, 0, 360, 1),
                p("Насыщенность от", "Minimum saturation", .3f, 0, 1, .01f), p("Насыщенность до", "Maximum saturation", 1, 0, 1, .01f),
                p("Яркость от", "Minimum brightness", .2f, 0, 1, .01f), p("Яркость до", "Maximum brightness", 1, 0, 1, .01f),
                c("Вывод", "Output", 0, "Keyed image", "Matte")),
        BLUR("Blur", "Blur",
                p("Радиус X, px", "X radius, px", 6f, 0f, 32f, 1f), p("Радиус Y, px (−1 = X)", "Y radius, px (−1 = X)", -1, -1, 1280, 1),
                c("Фильтр", "Filter", 0, "Box", "Gaussian", "Triangle"),
                c("Границы", "Extend mode", 0, "Hold", "Repeat", "Mirror", "Transparent")),
        LEVEL("Level", "Level",
                p("Яркость", "Brightness", 0f, -1f, 1f, .01f),
                p("Контраст", "Contrast", 1f, 0f, 3f, .01f),
                p("Гамма", "Gamma", 1f, .1f, 4f, .01f),
                p("Непрозрачность", "Opacity", 1f, 0f, 1f, .01f),
                p("Чёрный на входе", "Input black point", 0, 0, 1, .01f), p("Белый на входе", "Input white point", 1, 0, 1, .01f),
                p("Чёрный на выходе", "Output black point", 0, 0, 1, .01f), p("Белый на выходе", "Output white point", 1, 0, 1, .01f),
                c("Инверсия", "Invert", 0, "Выкл.", "Вкл.")),
        HSV_ADJUST("HSVAdjust", "HSV Adjust",
                p("Оттенок, °", "Hue, °", 0f, -180f, 180f, 1f),
                p("Насыщенность", "Saturation", 1f, 0f, 2f, .01f),
                p("Яркость", "Brightness", 1f, 0f, 2f, .01f), p("Центр оттенка, °", "Hue center, °", 120, 0, 360, 1),
                p("Ширина оттенка, °", "Hue width, °", 360, 0, 360, 1), p("Мягкость, °", "Softness, °", 0, 0, 180, 1)),
        INVERT("Invert", "Invert",
                p("Сила инверсии", "Invert strength", 1f, 0f, 1f, .01f), c("Red", 1, "Выкл.", "Вкл."),
                c("Green", 1, "Выкл.", "Вкл."), c("Blue", 1, "Выкл.", "Вкл."), c("Alpha", 0, "Выкл.", "Вкл.")),
        EDGE_DETECT("EdgeDetect", "Edge Detect",
                p("Сила контуров", "Edge strength", 1f, 0f, 4f, .01f),
                c("Канал", "Channel", 0, "Luminance", "Red", "Green", "Blue", "Alpha"), p("Шаг, px", "Step, px", 1, 1, 24, 1),
                c("Вывод", "Output", 0, "Edges", "Overlay"), p("Красный", "Red", 1, 0, 1, .01f),
                p("Зелёный", "Green", 1, 0, 1, .01f), p("Синий", "Blue", 1, 0, 1, .01f)),
        PIXELATE("Pixelate", "Pixelate",
                p("Ширина блока, px", "Block width, px", 10f, 1f, 64f, 1f),
                p("Высота блока, px (−1 = ширина)", "Block height, px (−1 = width)", -1, -1, 2560, 1), p("Смешивание", "Blend", 1, 0, 1, .01f)),
        MIRROR("Mirror", "Mirror",
                p("По горизонтали", "Horizontal", 1f, 0f, 1f, 1f),
                p("По вертикали", "Vertical", 0f, 0f, 1f, 1f), p("Ось X", "X axis", .5f, 0, 1, .01f),
                p("Ось Y", "Y axis", .5f, 0, 1, .01f), p("Угол, °", "Angle, °", 0, -180, 180, 1),
                c("Границы", "Extend mode", 0, "Hold", "Repeat", "Mirror", "Transparent")),
        THRESHOLD("Threshold", "Threshold",
                p("Порог яркости", "Brightness threshold", .5f, 0f, 1f, .01f),
                c("Канал", "Channel", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average"),
                c("Условие", "Condition", 0, "≥", "<", ">", "≤"), c("Вывод", "Output", 0, "Matte", "Source alpha")),
        NULL("Null", 1),
        COMPOSITE("Composite", 4, c("Режим", "Mode", 0, "Over", "Add", "Multiply", "Screen", "Difference",
                "Subtract", "Min", "Max", "Overlay", "Hard Light", "Soft Light", "Dodge", "Burn", "Exclusion",
                "Under", "Atop", "Inside", "Outside", "Xor", "Average", "Divide"),
                p("Смешивание", "Blend", 1, 0, 1, .01f), c("Подгонка слоя", "Layer fit", 0, "Fit", "Fill", "Stretch",
                        "Fit Horizontal", "Fit Vertical", "Native"), c("Фильтр слоя", "Layer filter", 1, "Nearest", "Linear"),
                c("Обратный порядок слоёв", "Reverse layer order", 0, "Выкл.", "Вкл."),
                c("Неподвижный слой", "Fixed layer", 0, "Input 1", "Input 2", "Input 3", "Input 4"),
                c("Выбрать вход", "Select input", 0, "Выкл.", "Вкл."), p("Индекс входа", "Input index", 0, 0, 3, 1),
                p("Смещение слоя X", "Layer X offset", 0, -1, 1, .01f), p("Смещение слоя Y", "Layer Y offset", 0, -1, 1, .01f),
                p("Масштаб слоя", "Layer scale", 1, 0, 4, .01f), p("Поворот слоя, °", "Layer rotation, °", 0, -180, 180, 1),
                c("Смешивание старых проектов", "Legacy blend", 0, "Выкл.", "Вкл."),
                c("Выравнивание по X", "Horizontal alignment", 0, "Center", "Left", "Right"),
                c("Выравнивание по Y", "Vertical alignment", 0, "Center", "Top", "Bottom")),
        SWITCH("Switch", 4, p("Индекс входа", "Input index", 0, -128, 128, .01f), c("Плавное переключение", "Smooth switching", 0, "Выкл.", "Вкл."),
                c("За пределами", "Outside range", 0, "Clamp", "Loop", "ZigZag")),
        SELECT("Select", 0),
        CACHE("Cache", 1, p("Кадров в памяти", "Frames in memory", 16, 1, 120, 1),
                p("Кадров назад", "Frames back", 0, -119, 119, .01f), c("Заморозить кеш", "Freeze cache", 0, "Выкл.", "Вкл."),
                p("Шаг, кадры", "Step, frames", 1, 1, 120, 1), c("Интерполяция", "Interpolation", 0, "Выкл.", "Вкл."),
                c("Сброс", "Reset", 0, "Выкл.", "Вкл.")),
        FEEDBACK("Feedback", 2, p("Остаток прошлого кадра", "Previous frame amount", .82f, 0, 1, .01f),
                p("Масштаб прошлого кадра", "Previous frame scale", 1.02f, .7f, 1.3f, .01f),
                p("Поворот за кадр, °", "Rotation per frame, °", 0, -30, 30, .1f), p("Смещение X", "X offset", 0, -.2f, .2f, .001f),
                p("Смещение Y", "Y offset", 0, -.2f, .2f, .001f), c("Сброс истории", "Reset history", 0, "Нет", "Да")),
        TIME_MACHINE("Time Machine", 2, p("Кадров в памяти", "Frames in memory", 24, 1, 120, 1),
                p("Задержка, кадры", "Delay, frames", 8, 0, 119, 1), c("Карта задержки", "Delay map", 0, "Светлое позже", "Тёмное позже"),
                p("Кадр для чёрного", "Frame at black", -119, -119, 0, 1), p("Кадр для белого", "Frame at white", 0, -119, 0, 1)),
        DISPLACE("Displace", 2, p("Смещение X", "X offset", .08f, -1, 1, .01f), p("Смещение Y", "Y offset", .08f, -1, 1, .01f),
                c("Каналы карты", "Map channels", 0, "Red / Green", "Luminance", "Red / Blue", "Custom"),
                c("Края", "Extend mode", 0, "Clamp", "Repeat", "Transparent"), p("Середина X", "X midpoint", .5f, 0, 1, .01f),
                p("Середина Y", "Y midpoint", .5f, 0, 1, .01f), c("Учитывать пропорции", "Respect aspect ratio", 0, "Выкл.", "Вкл."),
                p("Сдвиг карты X", "Map X offset", 0, -1, 1, .01f), p("Сдвиг карты Y", "Map Y offset", 0, -1, 1, .01f),
                c("Канал X", "X channel", 1, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Канал Y", "Y channel", 2, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Ось Y вверх", "Y axis points up", 0, "Выкл.", "Вкл.")),
        NOISE("Noise", 0, p("Масштаб", "Scale", 6, 1, 100, .1f), p("Seed", 0, -100, 100, 1),
                p("Скорость", "Speed", .5f, -4, 4, .01f), p("Октавы", "Octaves", 3, 1, 8, 1), p("Яркость", "Brightness", 1, 0, 2, .01f),
                c("Режим", "Mode", 0, "Mono", "RGB"), p("Контраст", "Contrast", 1, 0, 4, .01f),
                p("Смещение X", "X offset", 0, -4, 4, .01f), p("Смещение Y", "Y offset", 0, -4, 4, .01f),
                c("Алгоритм", "Algorithm", 0, "Smooth Value", "Perlin", "White", "Cell"),
                p("Усиление гармоник", "Harmonic gain", .5f, 0, 1, .01f), p("Степень", "Exponent", 1, .1f, 8, .01f),
                c("Учитывать пропорции", "Respect aspect ratio", 0, "Выкл.", "Вкл.")),
        RAMP("Ramp", 0, c("Форма", "Shape", 0, "Linear", "Radial", "Angular", "Diamond"),
                p("Угол, °", "Angle, °", 0, 0, 360, 1), p("Повтор", "Repeat", 1, .1f, 12, .01f),
                p("Фаза", "Phase", 0, -1, 1, .01f), c("За краем", "Outside bounds", 0, "Clamp", "Repeat", "Mirror"),
                p("Центр X", "X center", .5f, 0, 1, .01f), p("Центр Y", "Y center", .5f, 0, 1, .01f),
                p("Начало R", "R start", 0, 0, 1, .01f), p("Начало G", "G start", 0, 0, 1, .01f), p("Начало B", "B start", 0, 0, 1, .01f),
                p("Конец R", "R end", 1, 0, 1, .01f), p("Конец G", "G end", 1, 0, 1, .01f), p("Конец B", "B end", 1, 0, 1, .01f),
                p("Начало A", "A start", 1, 0, 1, .01f), p("Конец A", "A end", 1, 0, 1, .01f),
                c("Интерполяция", "Interpolation", 0, "Linear", "Smooth", "Step")),
        CONSTANT("Constant", 0, p("Красный", "Red", .2f, 0, 1, .01f), p("Зелёный", "Green", .4f, 0, 1, .01f),
                p("Синий", "Blue", .9f, 0, 1, .01f), p("Альфа", "Alpha", 1, 0, 1, .01f),
                c("Единицы RGBA", "RGBA units", 0, "Unit", "8 bit", "16 bit"), c("Умножить RGB на альфу", "Premultiply RGB by alpha", 0, "Выкл.", "Вкл.")),
        CIRCLE("Circle", 0, p("Центр X", "X center", .5f, 0, 1, .01f), p("Центр Y", "Y center", .5f, 0, 1, .01f),
                p("Радиус X", "X radius", .22f, 0, 1, .01f), p("Радиус Y", "Y radius", .22f, 0, 1, .01f),
                p("Толщина контура (0 = заливка)", "Stroke width (0 = fill)", 0, 0, .3f, .005f), p("Угол, °", "Angle, °", 0, -180, 180, 1),
                p("Красный", "Red", 1, 0, 1, .01f), p("Зелёный", "Green", 1, 0, 1, .01f),
                p("Синий", "Blue", 1, 0, 1, .01f), p("Альфа", "Alpha", 1, 0, 1, .01f),
                p("Стороны (0 = эллипс)", "Sides (0 = ellipse)", 0, 0, 128, 1), p("Начало дуги, °", "Arc start, °", 0, -360, 360, 1),
                p("Длина дуги, °", "Arc length, °", 360, -360, 360, 1), c("Сглаживание", "Smoothing", 1, "Выкл.", "Вкл."),
                c("Единицы радиуса", "Radius units", 0, "Fraction Aspect", "Fraction", "Pixels")),
        RECTANGLE("Rectangle", 0, p("Центр X", "X center", .5f, 0, 1, .01f), p("Центр Y", "Y center", .5f, 0, 1, .01f),
                p("Ширина", "Width", .5f, 0, 1, .01f), p("Высота", "Height", .5f, 0, 1, .01f),
                p("Скругление", "Corner radius", 0, 0, .3f, .005f), p("Угол, °", "Angle, °", 0, -180, 180, 1),
                p("Красный", "Red", 1, 0, 1, .01f), p("Зелёный", "Green", 1, 0, 1, .01f),
                p("Синий", "Blue", 1, 0, 1, .01f), p("Альфа", "Alpha", 1, 0, 1, .01f),
                p("Толщина контура (0 = заливка)", "Stroke width (0 = fill)", 0, 0, .3f, .005f),
                c("Сглаживание", "Smoothing", 1, "Выкл.", "Вкл."), c("Единицы размера", "Size units", 0, "Fraction", "Pixels", "Fraction Aspect")),
        TEXT("Text", 0, p("Позиция X", "X position", .5f, 0, 1, .01f), p("Позиция Y", "Y position", .5f, 0, 1, .01f),
                p("Размер относительно высоты", "Size relative to height", .14f, .01f, 1, .01f), c("Выравнивание", "Alignment", 1, "Left", "Center", "Right"),
                p("Межстрочный интервал", "Line spacing", 1.2f, .5f, 3, .05f), c("Шрифт", "Font", 0, "Sans", "Serif", "Mono"),
                c("Начертание", "Font style", 0, "Normal", "Bold", "Italic", "Bold Italic"),
                p("Красный", "Red", 1, 0, 1, .01f), p("Зелёный", "Green", 1, 0, 1, .01f),
                p("Синий", "Blue", 1, 0, 1, .01f), p("Альфа", "Alpha", 1, 0, 1, .01f),
                c("Вертикаль", "Vertical", 0, "Center", "Top", "Bottom"), p("Макс. ширина", "Max width", 1, .01f, 1, .01f),
                c("Перенос строк", "Wrap text", 0, "Выкл.", "Вкл.")),
        CROP("Crop", 1, p("Слева", "Left", 0, -1, 1, .01f), p("Сверху", "Top", 0, -1, 1, .01f),
                p("Справа", "Right", 0, -1, 1, .01f), p("Снизу", "Bottom", 0, -1, 1, .01f),
                c("Размер", "Size", 0, "Обрезать", "Оставить холст"), c("Границы", "Extend mode", 2, "Hold", "Repeat", "Transparent", "Mirror")),
        FIT("Fit", 1, c("Режим", "Mode", 0, "Contain", "Cover", "Stretch", "Native", "Fit Horizontal", "Fit Vertical"),
                p("Смещение X", "X offset", 0, -.5f, .5f, .01f), p("Смещение Y", "Y offset", 0, -.5f, .5f, .01f),
                p("Масштаб", "Scale", 1, 0, 3, .01f), p("Ширина", "Width", 1280, 16, 1920, 1), p("Высота", "Height", 720, 16, 1080, 1),
                c("Выровнять X", "Horizontal alignment", 1, "Left", "Center", "Right"), c("Выровнять Y", "Vertical alignment", 1, "Top", "Center", "Bottom"),
                p("Фон R", "R background", 0, 0, 1, .01f), p("Фон G", "G background", 0, 0, 1, .01f), p("Фон B", "B background", 0, 0, 1, .01f), p("Фон A", "A background", 0, 0, 1, .01f)),
        FLIP("Flip", 1, c("Горизонталь", "Horizontal", 0, "Выкл.", "Вкл."), c("Вертикаль", "Vertical", 0, "Выкл.", "Вкл."),
                c("Переставить оси", "Swap axes", 0, "Off", "Transpose", "Anti-transpose")),
        RESOLUTION("Resolution", 1, p("Ширина", "Width", 320, 1, 1920, 1), p("Высота", "Height", 180, 1, 1080, 1),
                c("Фильтр", "Filter", 1, "Nearest", "Linear"), c("Режим", "Mode", 2, "Contain", "Cover", "Stretch"),
                c("Качественное уменьшение", "High-quality downsampling", 0, "Выкл.", "Вкл.")),
        TILE("Tile", 1, p("Повторы X", "X repeats", 2, .1f, 16, .1f), p("Повторы Y", "Y repeats", 2, .1f, 16, .1f),
                p("Сдвиг X", "X shift", 0, -1, 1, .01f), p("Сдвиг Y", "Y shift", 0, -1, 1, .01f),
                c("Границы", "Extend mode", 0, "Repeat", "Mirror", "Clamp", "Transparent"), p("Обрезка слева", "Crop left", 0, 0, 1, .01f),
                p("Обрезка справа", "Crop right", 0, 0, 1, .01f), p("Обрезка сверху", "Crop top", 0, 0, 1, .01f),
                p("Обрезка снизу", "Crop bottom", 0, 0, 1, .01f)),
        CORNER_PIN("CornerPin", "Corner Pin", 1, p("Верхний левый X", "Top left X", 0, -1, 2, .01f),
                p("Верхний левый Y", "Top left Y", 0, -1, 2, .01f), p("Верхний правый X", "Top right X", 1, -1, 2, .01f),
                p("Верхний правый Y", "Top right Y", 0, -1, 2, .01f), p("Нижний правый X", "Bottom right X", 1, -1, 2, .01f),
                p("Нижний правый Y", "Bottom right Y", 1, -1, 2, .01f), p("Нижний левый X", "Bottom left X", 0, -1, 2, .01f),
                p("Нижний левый Y", "Bottom left Y", 1, -1, 2, .01f), c("Фильтр", "Filter", 1, "Nearest", "Linear"), c("Режим", "Mode", 0, "Pin", "Extract")),
        LENS_DISTORT("LensDistort", "Lens Distort", 1, p("Радиальная дисторсия K1", "Radial distortion K1", 0, -2, 2, .01f),
                p("Радиальная дисторсия K2", "Radial distortion K2", 0, -2, 2, .01f), p("Центр X", "X center", .5f, 0, 1, .01f),
                p("Центр Y", "Y center", .5f, 0, 1, .01f), p("Масштаб", "Scale", 1, .1f, 3, .01f),
                c("Края", "Extend mode", 0, "Transparent", "Clamp", "Repeat"), p("Радиальная K3", "Radial K3", 0, -2, 2, .01f),
                p("Тангенциальная P1", "Tangential P1", 0, -2, 2, .01f), p("Тангенциальная P2", "Tangential P2", 0, -2, 2, .01f),
                c("Обратная дисторсия", "Inverse distortion", 0, "Выкл.", "Вкл.")),
        BLOOM("Bloom", 1, p("Порог", "Threshold", .7f, 0, 1, .01f), p("Мягкость порога", "Threshold softness", .15f, 0, 1, .01f),
                p("Радиус, px", "Radius, px", 30, 0, 160, 1), p("Интенсивность", "Intensity", .9f, 0, 5, .01f),
                c("Режим", "Mode", 0, "Add", "Screen", "Glow with alpha", "Input", "Preprocess", "Opaque glow"),
                p("Чёрный на входе", "Input black point", 0, 0, 1, .01f), p("Гамма на входе", "Input gamma", 1, .05f, 10, .01f),
                p("Яркость на входе", "Input brightness", 1, 0, 10, .01f), p("Мин. доля радиуса", "Min radius fraction", .2f, 0, 1, .01f),
                p("Макс. доля радиуса", "Max radius fraction", 1, 0, 1, .01f), p("S-кривая", "S-curve", 0, 0, 1, .01f),
                p("Заполнение", "Fill", 0, 0, 1, .01f), p("Усиление фона", "Background gain", 1, 0, 10, .01f)),
        LUMA_BLUR("LumaBlur", "Luma Blur", 2, p("Мин. радиус, px", "Min radius, px", 0, 0, 64, 1),
                p("Макс. радиус, px", "Max radius, px", 36, 0, 160, 1), p("Гамма карты", "Map gamma", 1, .05f, 5, .01f),
                c("Инверсия карты", "Invert map", 0, "Выкл.", "Вкл."),
                c("Канал карты", "Map channel", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average"),
                p("Чёрный карты", "Map black point", 0, 0, 1, .01f), p("Белый карты", "Map white point", 1, 0, 1, .01f)),
        MONOCHROME("Monochrome", 1, c("Канал", "Channel", 0, "Luminance", "Red", "Green", "Blue", "Alpha", "Average", "Custom", "RGBA Average"),
                p("Смешивание", "Blend", 1, 0, 1, .01f), p("Вес R", "R weight", .2126f, 0, 1, .001f),
                p("Вес G", "G weight", .7152f, 0, 1, .001f), p("Вес B", "B weight", .0722f, 0, 1, .001f),
                p("Оттенок R", "R tint", 1, 0, 1, .01f), p("Оттенок G", "G tint", 1, 0, 1, .01f),
                p("Оттенок B", "B tint", 1, 0, 1, .01f),
                c("Альфа", "Alpha", 0, "Preserve", "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average")),
        RGB_KEY("RGBKey", "RGB Key", 1, p("Красный", "Red", 0, 0, 1, .01f), p("Зелёный", "Green", 1, 0, 1, .01f),
                p("Синий", "Blue", 0, 0, 1, .01f), p("Допуск", "Tolerance", .22f, 0, 1, .01f),
                p("Мягкость", "Softness", .10f, 0, 1, .01f), p("Сила удаления оттенка", "Despill strength", 0, 0, 1, .01f),
                c("Вывод", "Output", 0, "RGBA", "Маска", "Инвертированная маска"), c("Метод", "Method", 1, "RGB distance", "Channel ranges"),
                p("R от", "R minimum", 0, 0, 1, .01f), p("R до", "R maximum", .36f, 0, 1, .01f),
                p("R мягкость снизу", "R lower softness", 0, 0, 1, .01f), p("R мягкость сверху", "R upper softness", .08f, 0, 1, .01f),
                p("G от", "G minimum", .45f, 0, 1, .01f), p("G до", "G maximum", 1, 0, 1, .01f),
                p("G мягкость снизу", "G lower softness", .08f, 0, 1, .01f), p("G мягкость сверху", "G upper softness", 0, 0, 1, .01f),
                p("B от", "B minimum", 0, 0, 1, .01f), p("B до", "B maximum", .36f, 0, 1, .01f),
                p("B мягкость снизу", "B lower softness", 0, 0, 1, .01f), p("B мягкость сверху", "B upper softness", .08f, 0, 1, .01f),
                c("Инвертировать новую альфу", "Invert new alpha", 0, "Выкл.", "Вкл."), c("Альфа", "Alpha", 0, "Source × New", "New")),
        MATTE("Matte", 3, c("Канал маски", "Mask channel", 4, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average",
                "RGBA Average", "RGB Max", "RGBA Max"),
                c("Комбинация", "Combine", 0, "Multiply", "Replace", "Min", "Max"),
                c("Инверсия", "Invert", 0, "Выкл.", "Вкл."), p("Сила", "Strength", 1, 0, 1, .01f),
                p("Уровень чёрного", "Black level", 0, 0, 1, .01f), p("Уровень белого", "White level", 1, 0, 1, .01f),
                c("Поменять входы", "Swap inputs", 0, "Выкл.", "Вкл.")),
        LOOKUP("Lookup", 2, c("Индекс", "Index", 6, "Luminance", "Red", "Green", "Blue", "Alpha", "RGB отдельно",
                "RGBA отдельно", "RGBA Average"),
                p("Строка таблицы", "Lookup row", .5f, 0, 1, .01f), p("Сдвиг индекса", "Index offset", 0, -1, 1, .01f),
                p("Масштаб индекса", "Index scale", 1, -2, 2, .01f), p("Смешивание", "Blend", 1, 0, 1, .01f),
                c("Линия UV", "UV line", 0, "Выкл.", "Вкл."), p("Тёмное U", "Dark U", 0, 0, 1, .01f), p("Тёмное V", "Dark V", .5f, 0, 1, .01f),
                p("Светлое U", "Light U", 1, 0, 1, .01f), p("Светлое V", "Light V", .5f, 0, 1, .01f),
                p("Минимум индекса", "Minimum index", 0, 0, 1, .01f), p("Максимум индекса", "Maximum index", 1, 0, 1, .01f)),
        OPTICAL_FLOW("OpticalFlow", "Optical Flow", 1, p("Радиус поиска, px", "Search radius, px", 8, 1, 24, 1),
                p("Размер блока, px", "Block size, px", 8, 3, 32, 1), p("Чувствительность", "Sensitivity", .04f, 0, .5f, .01f),
                p("Усиление", "Gain", 1, 0, 8, .01f), c("Вывод", "Output", 0, "Vectors RG", "Magnitude", "Направление в цвете"),
                c("Сетка", "Grid", 0, "Legacy", "1×1", "2×2", "4×4"), c("Качество", "Quality", 1, "Low", "Medium", "High"),
                c("Ошибка в синем", "Error in blue channel", 0, "Выкл.", "Вкл."), p("Доп. усиление Y", "Additional Y gain", 1, 0, 8, .01f),
                c("Ручное время", "Manual time", 0, "Выкл.", "Вкл."), p("Отметка времени, с", "Timestamp, s", 0, 0, 300, .01f),
                c("Единицы", "Units", 0, "Per frame (legacy)", "Screen widths/s")),
        SLOPE("Slope", 1, p("Шаг, px", "Step, px", 1, 1, 16, 1), p("Усиление", "Gain", 1, 0, 10, .01f),
                c("Канал", "Channel", 0, "Luminance", "Red", "Green", "Blue", "Alpha"),
                c("Вывод", "Output", 0, "XY → RG", "Magnitude", "Normal map"), p("Нулевой уровень", "Zero level", .5f, 0, 1, .01f),
                c("Границы", "Extend mode", 0, "Hold", "Repeat", "Transparent", "Mirror"),
                c("Канал Y", "Y channel", 0, "Same", "Luminance", "Red", "Green", "Blue", "Alpha", "RGB Average", "RGBA Average"),
                c("Ось Y вверх", "Y axis points up", 0, "Выкл.", "Вкл."),
                c("Разность", "Difference", 0, "Previous / Next", "Previous / Current", "Current / Next")),
        GLSL("GLSL", 4, p("Параметр uValue", "uValue parameter", 1, -10, 10, .01f),
                p("Скорость uTime", "uTime speed", 1, -4, 4, .01f), c("Кадры с uTime", "Animate uTime", 1, "Выкл.", "Вкл.")),
        TEXTURE_3D("Texture3D", "Texture 3D", 1, p("Глубина, кадры", "Depth, frames", 16, 1, 120, 1),
                p("Положение среза", "Slice position", 1, 0, 1, .01f), c("Интерполяция", "Interpolation", 0, "Nearest", "Blend"),
                c("Плоскость среза", "Slice plane", 0, "XY", "XZ", "YZ"), c("Тип", "Type", 0, "3D Texture", "2D Texture Array"),
                c("Активно", "Active", 1, "Выкл.", "Вкл."), p("Шаг, кадры", "Step, frames", 1, 1, 120, 1),
                c("Сброс", "Reset", 0, "Выкл.", "Вкл.")),
        DEVICE_IN("DeviceIn", "Device In", 0, c("Камера", "Camera", 0, "Задняя", "Передняя"),
                p("Частота захвата", "Capture rate", 24, 5, 60, 1), c("Зеркало", "Mirror", 0, "Выкл.", "Вкл."),
                p("Дополнительный поворот, °", "Extra rotation, °", 0, -180, 180, 1), c("Активно", "Active", 1, "Выкл.", "Вкл."),
                c("Захват", "Capture", 1, "Выкл.", "Вкл."), p("Экспокоррекция, EV", "Exposure compensation, EV", 0, -6, 6, .1f)),
        MATH_CONSTANT("MathConstant", "Constant", 0, p("chan1", 1, -10, 10, .01f),
                p("chan2", 0, -10, 10, .01f), p("chan3", 0, -10, 10, .01f), p("chan4", 0, -10, 10, .01f),
                p("chan5", 0, -10, 10, .01f), p("chan6", 0, -10, 10, .01f)),
        MATH_NULL("Null", "Null", 1, p("Резервное значение", "Fallback value", 0, -10, 10, .01f)),
        MATH_OP("Math", "Math", 2, c("Операция", "Operation", 0, "Add", "Subtract", "Multiply", "Divide", "Min", "Max",
                "Power", "Modulo", "Average", "Length"),
                p("Резерв A", "Fallback A", 0, -10, 10, .01f), p("Резерв B", "Fallback B", 1, -10, 10, .01f),
                p("Прибавить до усиления", "Pre-gain offset", 0, -10, 10, .01f), p("Умножить на", "Multiply by", 1, -10, 10, .01f),
                p("Прибавить после усиления", "Post-gain offset", 0, -10, 10, .01f),
                c("Операция перед объединением", "Pre-combine operation", 0, "Off", "Negate", "Abs", "Sqrt", "Square", "Reciprocal"),
                c("Операция после объединения", "Post-combine operation", 0, "Off", "Negate", "Abs", "Sqrt", "Square", "Reciprocal"),
                c("Округление", "Rounding", 0, "Off", "Floor", "Ceil", "Round")),
        LFO("LFO", "LFO", 2, lfoParameters()),
        MATH_RANGE("Range", "Range", 1, p("Вход от", "Input minimum", 0, -5, 5, .01f), p("Вход до", "Input maximum", 1, -5, 5, .01f),
                p("Выход от", "Output minimum", 0, -5, 5, .01f), p("Выход до", "Output maximum", 1, -5, 5, .01f),
                c("За пределами", "Outside range", 1, "Extrapolate", "Clamp", "Loop", "ZigZag"), p("Резервное значение", "Fallback value", 0, -5, 5, .01f)),
        MATH_CLAMP("Clamp", "Ограничение", 1, p("Минимум", "Minimum", 0, -10, 10, .01f),
                p("Максимум", "Maximum", 1, -10, 10, .01f), p("Резервное значение", "Fallback value", 0, -10, 10, .01f)),
        MATH_QUANTIZE("Quantize", "Квантование", 1, p("Шаг", "Step", .25f, 0, 10, .01f),
                p("Начало сетки", "Grid origin", 0, -10, 10, .01f),
                c("Округление", "Rounding", 0, "До ближайшего", "Вниз", "Вверх"),
                p("Резервное значение", "Fallback value", 0, -10, 10, .01f)),
        MATH_LOGIC("Logic", "Логика", 2, c("Операция", "Operation", 0, "A И B", "A ИЛИ B", "A ИСКЛ. ИЛИ B",
                "НЕ (A И B)", "НЕ (A ИЛИ B)", "НЕ A"), p("Порог модуля", "Magnitude threshold", 0, 0, 10, .01f),
                p("Резерв A", "Fallback A", 0, -10, 10, .01f), p("Резерв B", "Fallback B", 0, -10, 10, .01f)),
        MATH_COMPARE("Compare", "Сравнение", 2, c("Условие", "Condition", 0, "A = B", "A ≠ B", "A < B", "A ≤ B", "A > B", "A ≥ B"),
                p("Допуск", "Tolerance", 0, 0, 10, .001f), p("Резерв A", "Fallback A", 0, -10, 10, .01f),
                p("Резерв B", "Fallback B", 0, -10, 10, .01f)),
        MATH_TRIG("Trig", "Тригонометрия", 1, c("Функция", "Function", 0, "sin", "cos", "tan", "asin", "acos", "atan"),
                c("Единицы угла", "Angle units", 0, "Радианы", "Градусы"),
                p("Резервное значение", "Fallback value", 0, -360, 360, .01f)),
        MATH_MIX("Mix", "Интерполяция", 3, p("Резерв A", "Fallback A", 0, -10, 10, .01f),
                p("Резерв B", "Fallback B", 1, -10, 10, .01f), p("Доля B", "Amount of B", .5f, 0, 1, .01f),
                c("Ограничить долю", "Clamp amount", 1, "Выкл.", "Вкл.")),
        MATH_RANDOM("Random", "Случайное число", 0, p("Зерно", "Seed", 0, -1000, 1000, 1),
                p("Обновлений в секунду", "Samples per second", 1, 0, 60, .01f),
                p("Минимум", "Minimum", 0, -10, 10, .01f), p("Максимум", "Maximum", 1, -10, 10, .01f)),
        MATH_PYTHON("Python", "Python", 3,
                p("P1", 1, 0, 4, .01f), p("P2", 0, -2, 2, .01f), p("P3", 0, -2, 2, .01f),
                p("P4", 0, -2, 2, .01f), p("P5", 0, -2, 2, .01f), p("P6", 0, -2, 2, .01f)),
        MATH_TABLE("Table","Таблица CSV / JSON",1,p("Столбец","Column",0,0,127,1),
            p("Кадров на строку","Frames per row",10,1,300,1),p("Сдвиг строк","Row offset",0,-100,100,1),
            c("Цикл","Loop",1,"Выкл.","Вкл."),c("Интерполяция","Interpolate",0,"Выкл.","Вкл."),
            p("Усиление","Gain",1,-10,10,.01f),p("Сдвиг","Bias",0,-10,10,.01f)),
        TOP_TABLE("DataView","Диаграмма и текст",1,p("Столбец (-1 = вход)","Column (-1 = input)",-1,-1,127,1),
            p("Кадров на строку","Frames per row",10,1,300,1),p("Сдвиг строк","Row offset",0,-100,100,1),
            c("Цикл","Loop",1,"Выкл.","Вкл."),c("Интерполяция","Interpolate",0,"Выкл.","Вкл."),
            c("Вид","Display",0,"Text","Number","Bars","Line"),p("Окно строк","Row window",16,2,128,1),
            p("Размер текста","Text size",.15f,.01f,.85f,.001f),
            p("Красный","Red",.43f,0,1,.01f),p("Зелёный","Green",.92f,0,1,.01f),p("Синий","Blue",1,0,1,.01f),
            p("Альфа","Alpha",1,0,1,.01f),p("Знаков после запятой","Decimals",1,0,6,1),
            p("Позиция X","X position",.5f,0,1,.001f),p("Позиция Y","Y position",.5f,0,1,.001f),
            p("Ширина","Width",1,.01f,1,.001f),p("Высота","Height",1,.01f,1,.001f),
            c("Выравнивание","Text alignment",1,"Left","Center","Right"),
            c("Шкала Y","Y axis",0,"Auto","Manual"),
            p("Минимум Y","Y minimum",0,-100,100,.01f),p("Максимум Y","Y maximum",100,-100,100,.01f),
            p("Ширина линии","Line width",.011f,.001f,.12f,.001f),
            c("Точки","Points",1,"None","All","Last"),
            p("Заливка графика","Area opacity",0,0,1,.01f),c("Полужирный","Bold",0,"Выкл.","Вкл."),
            c("Развёртка","Plot width",0,"Fit","Reveal")),
        MATH_GYRO("Gyro","Гироскоп",0,
            c("Датчик","Live sensor",1,"Выкл.","Вкл."),p("Сила","Gain",1,-4,4,.01f),p("Сглаживание, мс","Smoothing, ms",70,0,1000,1),
            p("Фикс. наклон X","Fixed pitch",0,-180,180,.1f),p("Фикс. наклон Y","Fixed roll",0,-90,90,.1f),p("Фикс. поворот Z","Fixed yaw",0,-180,180,.1f)),
        MATH_PAD("XYPad", "Пульт XY", 0,
                p("X",.5f,0,1,.001f),p("Y",.5f,0,1,.001f),p("Темп записи","Record BPM",120,20,400,.1f)),
        MATH_TIMELINE("Timeline", "Шкала времени", 0,
                p("Опорный FPS (0 = FPS проекта)", "Reference FPS (0 = project FPS)", 0, 0, 240, 1)),
        MATH_BEAT("Beat", "Ритм", 0,
                p("Темп, BPM", "Tempo, BPM", 120, 20, 300, .1f),
                p("Долей в периоде", "Beats per period", 1, .125f, 16, .125f),
                p("Сдвиг в долях", "Offset in beats", 0, -8, 8, .01f),
                p("Длина импульса", "Pulse width", .125f, 0, 1, .005f),
                p("Степень спада", "Decay exponent", 3, .1f, 12, .1f),
                p("Долей в такте", "Beats per bar", 4, 1, 16, 1)),
        MATH_SEQUENCER("Steps", "Шаговый секвенсор", 1, sequenceParameters()),
        MATH_ANIMATION("Animation", "Анимация", 1,
                c("До первого ключа", "Before first key", 0, "Удержание", "Цикл", "Туда и обратно", "Ноль"),
                c("После последнего ключа", "After last key", 0, "Удержание", "Цикл", "Туда и обратно", "Ноль"),
                c("Единицы входа", "Input index units", 0, "Доля кривой", "Кадры от нуля", "Секунды")),
        AUDIO_IN("AudioIn", "Audio In", 0, p("Усиление", "Gain", 1, 0, 8, .01f), c("Активно", "Active", 1, "Выкл.", "Вкл.")),
        AUDIO_FILE("AudioFile", "Audio File In", 0, p("Усиление", "Gain", 1, 0, 8, .01f),
                p("Скорость", "Speed", 1, .1f, 4, .01f), c("Воспроизведение", "Playback", 1, "Выкл.", "Вкл.")),
        AUDIO_BAND("AudioBand","Полоса частот",1,p("Нижняя частота, Гц","Low, Hz",45,10,19990,1),
            p("Верхняя частота, Гц","High, Hz",85,11,20000,1),p("Атака, мс","Attack, ms",15,0,3000,1),
            p("Спад, мс","Release, ms",140,0,5000,1),p("Усиление","Gain",1,0,20,.01f)),
        AUDIO_ANALYZE("AudioAnalyze", "Audio Analyze", 1,
                c("Канал chan1", "chan1 source", 0, "RMS", "Peak", "Bass", "Mid", "Treble"), p("Усиление", "Gain", 1, 0, 8, .01f),
                p("Сглаживание, с", "Smoothing, s", 0, 0, 5, .01f)),
        AUDIO_OUT("AudioOut", "Audio Out", 1, p("Громкость", "Volume", 1, 0, 1, .01f),
                c("Без звука", "Mute", 0, "Выкл.", "Вкл."), c("Активно", "Active", 1, "Выкл.", "Вкл.")),
        AUDIO_NULL("AudioNull", "Null", 1),
        AUDIO_COUNT("AudioCount", "Count", 3, p("Порог", "Threshold", .25f, 0, 1, .01f),
                p("Начальное значение", "Initial value", 0, -16, 16, 1), p("Шаг", "Step", 1, -16, 16, 1),
                c("Фронт", "Edge", 0, "Rising", "Falling", "Both"),
                c("Предел", "Limit", 0, "None", "Clamp", "Wrap"),
                p("Минимум", "Minimum", 0, -16, 16, 1), p("Максимум", "Maximum", 16, 0, 64, 1),
                c("Сброс", "Reset", 0, "Выкл.", "Вкл."), c("Отдельный порог спада", "Separate falling threshold", 0, "Выкл.", "Вкл."),
                p("Порог спада", "Falling threshold", .25f, 0, 1, .01f), p("Задержка нового счёта, с", "Count interval, s", 0, 0, 30, .01f),
                c("Условие сброса", "Reset condition", 0, "Rising", "While On", "Falling", "While Off")),
        AUDIO_LFO("AudioLFO", "LFO", 2, lfoParameters()),
        CHECKERBOARD("Checkerboard", 0, p("Столбцы", "Columns", 8, 1, 200, 1),
                p("Строки", "Rows", 6, 1, 200, 1), p("Сдвиг X, клетки", "X offset, cells", 0, -8, 8, .01f),
                p("Сдвиг Y, клетки", "Y offset, cells", 0, -8, 8, .01f),
                p("Светлый R", "Light R", .85f, 0, 1, .01f), p("Светлый G", "Light G", .85f, 0, 1, .01f),
                p("Светлый B", "Light B", .85f, 0, 1, .01f), p("Светлый A", "Light A", 1, 0, 1, .01f),
                p("Тёмный R", "Dark R", .15f, 0, 1, .01f), p("Тёмный G", "Dark G", .15f, 0, 1, .01f),
                p("Тёмный B", "Dark B", .15f, 0, 1, .01f), p("Тёмный A", "Dark A", 1, 0, 1, .01f)),
        GRID("Grid", 0, p("Столбцы", "Columns", 8, 1, 200, 1), p("Строки", "Rows", 6, 1, 200, 1),
                p("Сдвиг X, клетки", "X offset, cells", 0, -8, 8, .01f),
                p("Сдвиг Y, клетки", "Y offset, cells", 0, -8, 8, .01f),
                p("Толщина линии, доля клетки", "Line width, fraction of cell", .08f, 0, 1, .01f),
                p("Линия R", "Line R", .9f, 0, 1, .01f), p("Линия G", "Line G", .95f, 0, 1, .01f),
                p("Линия B", "Line B", 1, 0, 1, .01f), p("Линия A", "Line A", 1, 0, 1, .01f),
                p("Фон R", "Background R", 0, 0, 1, .01f), p("Фон G", "Background G", 0, 0, 1, .01f),
                p("Фон B", "Background B", 0, 0, 1, .01f), p("Фон A", "Background A", 0, 0, 1, .01f)),
        KALEIDOSCOPE("Kaleidoscope", 1, p("Секторы", "Sectors", 6, 1, 32, 1),
                p("Поворот, °", "Rotation, °", 0, -180, 180, 1), p("Приближение", "Zoom", 1, .1f, 8, .01f),
                p("Центр X", "Center X", .5f, 0, 1, .01f), p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                c("Границы", "Extend mode", 0, "Hold", "Repeat", "Transparent", "Mirror"),
                c("Фильтр", "Filter", 1, "Nearest", "Linear")),
        SHARPEN("Sharpen", 1, p("Сила", "Amount", 1, 0, 4, .01f),
                p("Радиус, px", "Radius, px", 1, 1, 24, 1), p("Порог", "Threshold", 0, 0, 1, .01f)),
        PLUGIN("Plugin", "Плагин", 0),
        CHANNEL_SHUFFLE("ChannelShuffle", "Channel Shuffle", 2,
                shuffleChannel("Источник красного", "Red source", 0),
                shuffleChannel("Источник зелёного", "Green source", 1),
                shuffleChannel("Источник синего", "Blue source", 2),
                shuffleChannel("Источник альфы", "Alpha source", 3),
                c("Фильтр второго входа", "Secondary filter", 1, "Nearest", "Linear")),
        POSTERIZE("Posterize", 1, p("Уровни", "Levels", 8, 2, 256, 1),
                c("Режим", "Mode", 0, "RGB", "Luminance"), p("Смешивание", "Blend", 1, 0, 1, .01f)),
        ALPHA_LEVELS("AlphaLevels", "Alpha Levels", 1,
                p("Усиление альфы", "Alpha gain", 1, 0, 8, .01f),
                p("Смещение альфы", "Alpha bias", 0, -1, 1, .01f),
                c("Инверсия", "Invert", 0, "Выкл.", "Вкл."), c("Вывод", "Output", 0, "RGBA", "Маска")),
        SCREEN_IN("ScreenIn", "Screen In", 0),
        SCREEN_OUT("ScreenOut", "Screen Out", 1, p("Непрозрачность слоя", "Layer opacity", .75f, 0f, 1f, .01f)),
        GEO_GLB("GLB","Модель GLB",0,
            p("Объект (0 = все)","Object (0 = all)",0,0,128,1),c("Вписать в сцену","Normalize size",1,"Выкл.","Вкл."),
            p("Размер","Size",2,.01f,20,.01f),p("Угол X, °","Rotate X, °",0,-360,360,.1f),
            p("Угол Y, °","Rotate Y, °",0,-360,360,.1f),p("Угол Z, °","Rotate Z, °",0,-360,360,.1f),
            p("Сдвиг X","Translate X",0,-10,10,.01f),p("Сдвиг Y","Translate Y",0,-10,10,.01f),p("Сдвиг Z","Translate Z",0,-10,10,.01f)),
        GEO_FIELD("Field","Поле влияния",2,
            p("Центр X","Center X",0,-10,10,.01f),p("Центр Y","Center Y",0,-10,10,.01f),p("Центр Z","Center Z",0,-10,10,.01f),
            p("Радиус","Radius",2,.001f,15,.01f),p("Ядро","Inner fraction",.2f,0,1,.01f),p("Сила","Strength",1,-2,2,.01f),
            p("Сдвиг X","Translate X",0,-5,5,.01f),p("Сдвиг Y","Translate Y",1,-5,5,.01f),p("Сдвиг Z","Translate Z",0,-5,5,.01f),
            p("Поворот X, °","Rotate X, °",0,-360,360,.1f),p("Поворот Y, °","Rotate Y, °",35,-360,360,.1f),p("Поворот Z, °","Rotate Z, °",0,-360,360,.1f),
            p("Масштаб","Scale",1,.01f,5,.01f),p("Смешивание цвета","Tint mix",.65f,0,1,.01f),
            p("Красный","Red",1,0,1,.01f),p("Зелёный","Green",.35f,0,1,.01f),p("Синий","Blue",.08f,0,1,.01f),
            c("Спад","Falloff",0,"Smooth","Linear","Hard","Cosine"),
            c("Радиус из входа 2","Use radius of input 2",0,"Выкл.","Вкл.")),
        GEO_BOX("Box", "Параллелепипед", 0,
                p("Ширина X", "Width X", 1.5f, .01f, 10, .01f),
                p("Высота Y", "Height Y", 1.5f, .01f, 10, .01f),
                p("Глубина Z", "Depth Z", 1.5f, .01f, 10, .01f)),
        GEO_SPHERE("Sphere", "Сфера", 0,
                p("Радиус", "Radius", 1, .01f, 10, .01f),
                p("Сегменты по широте", "Latitude segments", 16, 3, 64, 1),
                p("Сегменты по долготе", "Longitude segments", 24, 3, 64, 1)),
        GEO_PLANE("Plane", "Плоскость", 0,
                p("Ширина X", "Width X", 3, .01f, 10, .01f),
                p("Глубина Z", "Depth Z", 3, .01f, 10, .01f)),
        GEO_CYLINDER("Cylinder", "Цилиндр", 0,
                p("Радиус", "Radius", .75f, .01f, 10, .01f),
                p("Высота Y", "Height Y", 1.8f, .01f, 10, .01f),
                p("Сегменты", "Segments", 24, 3, 64, 1),
                c("Верхняя и нижняя грани", "Caps", 1, "Выкл.", "Вкл.")),
        GEO_TORUS("Torus", "Тор", 0,
                p("Радиус кольца", "Ring radius", 1, .01f, 10, .01f),
                p("Радиус трубки", "Tube radius", .32f, .01f, 5, .01f),
                p("Сегменты кольца", "Ring segments", 32, 3, 64, 1),
                p("Сегменты трубки", "Tube segments", 16, 3, 64, 1)),
        GEO_TRANSFORM("GeoTransform", "Преобразование 3D", 1,
                p("Смещение X", "Translate X", 0, -10, 10, .01f),
                p("Смещение Y", "Translate Y", 0, -10, 10, .01f),
                p("Смещение Z", "Translate Z", 0, -10, 10, .01f),
                p("Поворот X, °", "Rotate X, °", 0, -180, 180, 1),
                p("Поворот Y, °", "Rotate Y, °", 0, -180, 180, 1),
                p("Поворот Z, °", "Rotate Z, °", 0, -180, 180, 1),
                p("Масштаб X", "Scale X", 1, -5, 5, .01f),
                p("Масштаб Y", "Scale Y", 1, -5, 5, .01f),
                p("Масштаб Z", "Scale Z", 1, -5, 5, .01f)),
        GEO_MERGE("Merge", "Объединение", 4),
        GEO_COLOR("GeoColor", "Цвет", 1,
                p("Красный", "Red", .30f, 0, 1, .01f),
                p("Зелёный", "Green", .65f, 0, 1, .01f),
                p("Синий", "Blue", .95f, 0, 1, .01f)),
        GEO_NULL("GeoNull", "Без изменений", 1),
        GEO_SWITCH("GeoSwitch", "Переключатель", 4, p("Индекс входа", "Input index", 0, 0, 3, 1)),
        GEO_COPY("GeoCopy", "Копирование", 1,
                p("Экземпляры с оригиналом", "Instances including original", 3, 1, 32, 1),
                p("Шаг смещения X", "Translate X step", 1.5f, -10, 10, .01f),
                p("Шаг смещения Y", "Translate Y step", 0, -10, 10, .01f),
                p("Шаг смещения Z", "Translate Z step", 0, -10, 10, .01f),
                p("Шаг поворота X, °", "Rotate X step, °", 0, -180, 180, 1),
                p("Шаг поворота Y, °", "Rotate Y step, °", 0, -180, 180, 1),
                p("Шаг поворота Z, °", "Rotate Z step, °", 0, -180, 180, 1),
                p("Множитель масштаба", "Scale multiplier", 1, .01f, 3, .01f)),
        GEO_MIRROR("GeoMirror", "Отражение", 1, geoAxis(0),
                p("Положение плоскости", "Plane coordinate", 0, -10, 10, .01f),
                c("Оставить оригинал", "Keep original", 1, "Выкл.", "Вкл.")),
        GEO_ALIGN("GeoAlign", "Выравнивание", 1, geoAlignment("X", 2), geoAlignment("Y", 1), geoAlignment("Z", 2)),
        GEO_SUBDIVIDE("Subdivide", "Подразбиение", 1, p("Уровни", "Levels", 1, 0, 3, 1)),
        GEO_WELD("Weld", "Сварка вершин", 1, p("Допуск", "Tolerance", .001f, 0, .1f, .001f)),
        GEO_FLAT_NORMALS("FlatNormals", "Плоские нормали", 1),
        GEO_REVERSE("Reverse", "Разворот граней", 1),
        GEO_TRIANGLE_FILTER("TriangleFilter", "Фильтр треугольников", 1,
                p("Доля сохраняемых граней", "Keep fraction", .75f, 0, 1, .01f),
                p("Зерно", "Seed", 0, -1000, 1000, 1)),
        GEO_TWIST("Twist", "Скручивание", 1, p("Угол, °", "Angle, °", 90, -720, 720, 1), geoAxis(1)),
        GEO_BEND("Bend", "Изгиб", 1, p("Угол, °", "Angle, °", 45, -180, 180, 1), geoAxis(1)),
        GEO_TAPER("Taper", "Сужение", 1,
                p("Масштаб в начале", "Start scale", .5f, 0, 4, .01f),
                p("Масштаб в конце", "End scale", 1.5f, 0, 4, .01f), geoAxis(1)),
        GEO_SHEAR("Shear", "Скос", 1,
                p("X от Y", "X from Y", .5f, -4, 4, .01f), p("X от Z", "X from Z", 0, -4, 4, .01f),
                p("Y от X", "Y from X", 0, -4, 4, .01f), p("Y от Z", "Y from Z", 0, -4, 4, .01f),
                p("Z от X", "Z from X", 0, -4, 4, .01f), p("Z от Y", "Z from Y", 0, -4, 4, .01f)),
        GEO_SPHERIZE("Spherize", "Сферизация", 1,
                p("Сила", "Amount", .5f, 0, 1, .01f), p("Радиус (0 = авто)", "Radius (0 = auto)", 0, 0, 10, .01f)),
        GEO_GRID("GeoGrid", "Сетка", 0, p("Ширина X", "Width X", 3, .01f, 10, .01f),
                p("Глубина Z", "Depth Z", 3, .01f, 10, .01f),
                p("Столбцы", "Columns", 12, 1, 64, 1), p("Строки", "Rows", 12, 1, 64, 1)),
        GEO_DISK("Disk", "Диск", 0,
                p("Внешний радиус", "Outer radius", 1, .01f, 10, .01f),
                p("Внутренний радиус", "Inner radius", 0, 0, 10, .01f), p("Сегменты", "Segments", 48, 3, 128, 1)),
        GEO_CONE("Cone", "Конус", 0,
                p("Радиус", "Radius", .75f, .01f, 10, .01f), p("Высота Y", "Height Y", 1.8f, .01f, 10, .01f),
                p("Сегменты", "Segments", 24, 3, 128, 1), c("Основание", "Base cap", 1, "Выкл.", "Вкл.")),
        GEO_CAPSULE("Capsule", "Капсула", 0,
                p("Радиус", "Radius", .5f, .01f, 10, .01f),
                p("Высота цилиндра", "Cylinder height", 1.5f, 0, 10, .01f),
                p("Сегменты полусферы", "Hemisphere segments", 8, 1, 64, 1),
                p("Радиальные сегменты", "Radial segments", 24, 3, 128, 1)),
        GEO_ICOSPHERE("Icosphere", "Икосфера", 0, p("Радиус", "Radius", 1, .01f, 10, .01f),
                p("Подразбиения", "Subdivisions", 2, 0, 6, 1)),
        GEO_SUPERELLIPSOID("Superellipsoid", "Суперэллипсоид", 0,
                p("Радиус X", "Radius X", 1, .01f, 10, .01f),
                p("Радиус Y", "Radius Y", 1, .01f, 10, .01f),
                p("Радиус Z", "Radius Z", 1, .01f, 10, .01f),
                p("Степень по широте", "Latitude exponent", .65f, .15f, 2, .01f),
                p("Степень по долготе", "Longitude exponent", .65f, .15f, 2, .01f),
                p("Сегменты по широте", "Latitude segments", 24, 2, 128, 1),
                p("Сегменты по долготе", "Longitude segments", 36, 3, 128, 1)),
        GEO_RENDER("Render3D", "Рендер 3D", 1,
                c("Проекция", "Projection", 0, "Перспектива", "Ортографическая"),
                p("Камера X", "Camera X", 4, -20, 20, .01f),
                p("Камера Y", "Camera Y", 3, -20, 20, .01f),
                p("Камера Z", "Camera Z", 6, -20, 20, .01f),
                p("Цель X", "Target X", 0, -20, 20, .01f),
                p("Цель Y", "Target Y", 0, -20, 20, .01f),
                p("Цель Z", "Target Z", 0, -20, 20, .01f),
                p("Угол обзора, °", "Field of view, °", 45, 5, 160, 1),
                p("Высота ортографического вида", "Orthographic height", 6, .01f, 30, .01f),
                c("Режим", "Mode", 0, "С освещением", "Каркас"),
                p("Фоновое освещение", "Ambient light", .25f, 0, 1, .01f),
                p("Азимут света, °", "Light azimuth, °", 35, -180, 180, 1),
                p("Высота света, °", "Light elevation, °", 50, -90, 90, 1),
                p("Фон R", "Background R", 0, 0, 1, .01f),
                p("Фон G", "Background G", 0, 0, 1, .01f),
                p("Фон B", "Background B", 0, 0, 1, .01f),
                p("Фон A", "Background A", 0, 0, 1, .01f)),
        TOP_ADD("Add", 2, blendParameters()),
        TOP_ANALYZE("Analyze", 1,
                c("Операция", "Operation", 0, "Average", "Minimum", "Maximum", "Sum"),
                c("Канал", "Channel", 0, "RGBA", "Luminance", "Red", "Green", "Blue", "Alpha")),
        TOP_ANTI_ALIAS("Anti Alias", 1, p("Порог", "Threshold", .08f, 0, 1, .01f),
                p("Сила", "Strength", .8f, 0, 1, .01f)),
        TOP_CHANNEL_MIX("Channel Mix", 1, channelMatrix()),
        TOP_CHOP_TO("CHOP to", 1, c("Формат", "Format", 0, "Strip", "Bars", "RGB", "RGBA"),
                p("Минимум", "Minimum", 0, -10, 10, .01f),
                p("Максимум", "Maximum", 1, -10, 10, .01f)),
        TOP_CONVOLVE("Convolve", 1, convolutionParameters()),
        TOP_CUBE_MAP("Cube Map", 6, p("Сторона грани, px (0 = авто)", "Face size, px (0 = Auto)", 0, 0, 1024, 1)),
        TOP_DEPTH("Depth", 1,
                c("Проекция", "Projection", 0, "Перспектива", "Ортографическая"),
                p("Камера X", "Camera X", 4, -20, 20, .01f),
                p("Камера Y", "Camera Y", 3, -20, 20, .01f),
                p("Камера Z", "Camera Z", 6, -20, 20, .01f),
                p("Цель X", "Target X", 0, -20, 20, .01f),
                p("Цель Y", "Target Y", 0, -20, 20, .01f),
                p("Цель Z", "Target Z", 0, -20, 20, .01f),
                p("Угол обзора, °", "Field of view, °", 45, 5, 160, 1),
                p("Высота ортографического вида", "Orthographic height", 6, .01f, 30, .01f),
                p("Ближнее расстояние", "Near distance", .01f, .01f, 20, .01f),
                p("Дальнее расстояние", "Far distance", 20, .02f, 100, .01f)),
        TOP_DIFFERENCE("Difference", 2, blendParameters()),
        TOP_EMBOSS("Emboss", 1, p("Угол, °", "Angle, °", 45, -180, 180, 1),
                p("Сила", "Strength", 1, 0, 8, .01f), p("Радиус, px", "Radius, px", 1, 1, 16, 1)),
        TOP_FUNCTION("Function", 1,
                c("Функция", "Function", 0, "Sine", "Cosine", "Square Root", "Absolute", "Power", "Exponential", "Logarithm", "Invert"),
                p("Смешивание", "Mix", 1, 0, 1, .01f), p("Аргумент", "Argument", 2, -10, 10, .01f)),
        TOP_GLSL_MULTI("GLSL Multi", 8,
                p("Параметр uValue", "uValue parameter", 1, -10, 10, .01f),
                p("Скорость времени", "Time speed", 1, -8, 8, .01f),
                c("Время", "Time", 1, "Выкл.", "Вкл.")),
        TOP_HSV_TO_RGB("HSV to RGB", 1),
        TOP_LAYER_MIX("Layer Mix", 4,
                p("Слой 1", "Layer 1 opacity", 1, 0, 1, .01f),
                p("Слой 2", "Layer 2 opacity", 1, 0, 1, .01f),
                p("Слой 3", "Layer 3 opacity", 1, 0, 1, .01f),
                p("Слой 4", "Layer 4 opacity", 1, 0, 1, .01f)),
        TOP_LAYOUT("Layout", 4,
                p("Столбцы", "Columns", 2, 1, 4, 1), p("Интервал, px", "Gap, px", 0, 0, 100, 1),
                topFit()),
        TOP_LIMIT("Limit", 1, p("Минимум", "Minimum", 0, 0, 1, .01f),
                p("Максимум", "Maximum", 1, 0, 1, .01f), p("Усиление", "Gain", 1, -4, 4, .01f),
                c("Режим", "Mode", 0, "Clamp", "Wrap", "Mirror")),
        TOP_LUMA_LEVEL("Luma Level", 1, p("Яркость", "Brightness", 0, -1, 1, .01f),
                p("Контраст", "Contrast", 1, 0, 4, .01f), p("Гамма", "Gamma", 1, .01f, 4, .01f)),
        TOP_MATH("Math", 2,
                c("Операция", "Operation", 0, "Add", "Subtract", "Multiply", "Divide", "Minimum", "Maximum"),
                p("Константа B", "Constant B", 1, -8, 8, .01f),
                p("Усиление", "Gain", 1, -8, 8, .01f), p("Смещение", "Bias", 0, -8, 8, .01f)),
        TOP_MOVIE_FILE_OUT("Movie File Out", 1),
        TOP_MULTIPLY("Multiply", 2, blendParameters()),
        TOP_NORMAL_MAP("Normal Map", 1, p("Сила", "Strength", 2, 0, 16, .01f),
                p("Радиус, px", "Radius, px", 1, 1, 16, 1), c("Инвертировать Y", "Invert Y", 0, "Выкл.", "Вкл.")),
        TOP_OVER("Over", 2, blendParameters()),
        TOP_PROJECTION("Projection", 1,
                c("Проекция", "Projection", 0, "Equirectangular → Fisheye", "Cube Atlas → Equirectangular"),
                p("Поворот, °", "Yaw, °", 0, -180, 180, 1),
                p("Угол обзора, °", "Field of view, °", 180, 1, 360, 1)),
        TOP_REMAP("Remap", 2, p("Сила", "Strength", 1, 0, 1, .01f), topBoundary()),
        TOP_REORDER("Reorder", 2,
                shuffleChannel("Источник красного", "Red source", 0),
                shuffleChannel("Источник зелёного", "Green source", 1),
                shuffleChannel("Источник синего", "Blue source", 2),
                shuffleChannel("Источник альфы", "Alpha source", 3),
                c("Фильтр второго входа", "Secondary filter", 1, "Nearest", "Linear")),
        TOP_RGB_TO_HSV("RGB to HSV", 1),
        TOP_SCREEN("Screen", 2, blendParameters()),
        TOP_SCREEN_GRAB("Screen Grab", 0),
        TOP_SPECTRUM("Spectrum", 1,
                p("Сторона БПФ, px", "FFT size, px", 64, 32, 256, 32),
                p("Усиление", "Gain", 1, 0, 64, .01f)),
        TOP_SSAO("SSAO", 1, p("Радиус, px", "Radius, px", 4, 1, 32, 1),
                p("Сила", "Strength", 1, 0, 8, .01f), p("Смещение", "Bias", .015f, 0, 1, .005f)),
        TOP_SUBTRACT("Subtract", 2, blendParameters()),
        TOP_TONE_MAP("Tone Map", 1, c("Кривая", "Curve", 0, "Reinhard", "ACES", "Hable"),
                p("Экспозиция, EV", "Exposure, EV", 0, -8, 8, .01f),
                p("Точка белого", "White point", 4, .01f, 16, .01f)),
        TOP_VIDEO_STREAM_IN("Video Stream In", 0),
        TOP_VIDEO_STREAM_OUT("Video Stream Out", 1,
                p("Порт (0 = авто)", "Port (0 = Auto)", 0, 0, 65535, 1)),
        TOP_WEB_RENDER("Web Render", 0, c("JavaScript", "JavaScript", 0, "Выкл.", "Вкл.")),
        TOP_PARTICLES("Particles", "Частицы", 1, particleParameters()),
        TOP_MONTAGE("Montage", "Монтаж", Montage.PORTS,
                c("После последнего кадра", "After last frame", 0, "Удержание", "Цикл", "Прозрачность"),
                c("Кривая переходов", "Transition easing", 1, "Линейно", "Плавно", "Ускорение", "Замедление"),
                c("Размер источника", "Source fit", 1, "Вписать", "Заполнить", "Растянуть"),
                c("Время источника", "Source clock", 0, "Фрагмент", "Проект"),
                p("Мягкость границ", "Edge softness", .035f, 0, 1, .005f),
                p("Сдвиг, кадры", "Frame offset", 0, -300, 300, 1)),
        TOP_REGION("Region FX", 1,
                c("Режим", "Mode", 0, "Размыть область", "Мозаика", "Закрыть цветом", "Затемнить фон", "Лупа", "Размыть фон", "Обводка", "Цвет в области"),
                p("Центр X", "Center X", .5f, 0, 1, .01f),
                p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                p("Ширина", "Width", .36f, .01f, 1.5f, .01f),
                p("Высота", "Height", .34f, .01f, 1.5f, .01f),
                p("Скругление", "Roundness", .27f, 0, 1, .01f),
                p("Растушёвка", "Feather", .09f, 0, 1, .01f),
                p("Сила", "Amount", .6f, 0, 1, .01f),
                p("Красный", "Red", 1, 0, 1, .01f),
                p("Зелёный", "Green", .82f, 0, 1, .01f),
                p("Синий", "Blue", .17f, 0, 1, .01f)),
        TOP_BALANCE("Image Balance", 1,
                p("Экспозиция, EV", "Exposure, EV", 0, -3, 3, .01f),
                p("Тени", "Shadows", .38f, -1, 1, .01f),
                p("Света", "Highlights", 0, -1, 1, .01f),
                p("Сочность", "Vibrance", 0, -1, 1, .01f),
                p("Температура", "Temperature", 0, -1, 1, .01f),
                p("Оттенок", "Tint", 0, -1, 1, .01f),
                p("Автоконтраст", "Auto contrast", 0, 0, 1, .01f),
                p("Автобаланс белого", "Auto white balance", 0, 0, 1, .01f),
                p("Отсечение, %", "Clip tails, %", 1, 0, 10, .1f)),
        TOP_CLEANUP("Detail Repair", 1,
                p("Шум яркости", "Luma denoise", .7f, 0, 1, .01f),
                p("Шум цвета", "Chroma denoise", .58f, 0, 1, .01f),
                p("Порог границ", "Edge threshold", .16f, .01f, 1, .01f),
                p("Чёткость", "Clarity", 0, -1, 1, .01f),
                p("Радиус", "Radius", .35f, 0, 1, .01f)),
        TOP_HUE_RANGE("Hue Range", 1,
                p("Цвет, °", "Hue, °", 0, 0, 360, 1),
                p("Диапазон, °", "Width, °", 22, 0, 180, 1),
                p("Мягкость, °", "Falloff, °", 20, 0, 180, 1),
                p("Сдвиг тона, °", "Hue shift, °", 0, -180, 180, 1),
                p("Насыщенность внутри", "Inside saturation", 1, 0, 2, .01f),
                p("Насыщенность снаружи", "Outside saturation", 0, 0, 2, .01f),
                p("Мин. насыщенность", "Min saturation", .1f, 0, 1, .01f)),
        TOP_MOTION_BLUR("Lens Blur", 1,
                c("Режим", "Mode", 0, "По направлению", "К центру", "По окружности", "Полоса резкости"),
                p("Длина", "Length", .42f, 0, 1, .01f),
                p("Угол, °", "Angle, °", 0, -180, 180, 1),
                p("Центр X", "Center X", .5f, 0, 1, .01f),
                p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                p("В фокусе", "In focus", .24f, 0, 1, .01f),
                p("Растушёвка", "Feather", .24f, 0, 1, .01f),
                p("Выборки", "Samples", 9, 2, 24, 1)),
        TOP_CARD("Picture Frame", 1,
                c("Фон", "Background", 0, "Размытая копия", "Без фона", "Цвет фона"),
                p("Масштаб", "Scale", .87f, .05f, 1, .01f),
                p("Позиция X", "Position X", .5f, 0, 1, .01f),
                p("Позиция Y", "Position Y", .5f, 0, 1, .01f),
                p("Скругление", "Roundness", .08f, 0, 1, .01f),
                p("Толщина рамки", "Border width", .01f, 0, .15f, .001f),
                p("Тень", "Shadow", .5f, 0, 1, .01f),
                p("Размытие фона", "Backdrop blur", .7f, 0, 1, .01f),
                p("Яркость фона", "Backdrop brightness", .6f, 0, 1.5f, .01f),
                p("Красный", "Red", 1, 0, 1, .01f),
                p("Зелёный", "Green", 1, 0, 1, .01f),
                p("Синий", "Blue", 1, 0, 1, .01f)),
        TOP_MATTE_BARS("Frame Matte", 1,
                c("Режим", "Mode", 0, "Киноформат", "Градиент снизу", "Градиент сверху"),
                p("Формат кадра", "Aspect ratio", 2.39f, .3f, 4, .01f),
                p("Высота", "Height", .38f, 0, 1, .01f),
                p("Мягкость", "Softness", .96f, 0, 1, .01f),
                p("Плотность", "Opacity", 1, 0, 1, .01f),
                p("Красный", "Red", 0, 0, 1, .01f),
                p("Зелёный", "Green", 0, 0, 1, .01f),
                p("Синий", "Blue", 0, 0, 1, .01f)),
        TOP_CAMERA_MOVE("Camera Move", 1,
                p("Масштаб", "Zoom", 1.04f, 1, 3, .01f),
                p("Центр X", "Center X", .5f, 0, 1, .01f),
                p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                p("Поворот, °", "Rotation, °", 0, -45, 45, .1f),
                p("Дрожание", "Shake", .23f, 0, 1, .01f),
                p("Частота, Гц", "Frequency, Hz", 1.6f, 0, 18, .1f),
                p("Фаза", "Phase", 0, 0, 1, .01f),
                c("Автокадрирование", "Auto crop", 1, "Выкл.", "Вкл.")),
        TOP_IMPACT("Impact FX", 1,
                new Parameter("Стиль", "Style", CutStyle.names(true), CutStyle.names(false)),
                p("Сила", "Strength", .88f, 0, 1, .01f),
                p("Огибающая", "Envelope", 1, 0, 1, .01f),
                p("Фаза", "Phase", 0, 0, 1, .01f),
                p("Центр X", "Center X", .5f, 0, 1, .01f),
                p("Центр Y", "Center Y", .5f, 0, 1, .01f),
                p("Угол, °", "Angle, °", 0, -180, 180, .1f),
                p("Детали", "Detail", 1, .25f, 3, .01f),
                p("Вариант", "Seed", 7, 0, 999, 1),
                p("Красный", "Red", 1, 0, 1, .01f),
                p("Зелёный", "Green", .87f, 0, 1, .01f),
                p("Синий", "Blue", .62f, 0, 1, .01f));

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
            return tr(englishTitle(), title);
        }

        public String displayName() {
            if (this == TRANSFORM) return namePrefix;
            return this == VIDEO || isEffect() ? title() : namePrefix;
        }

        public String[] searchNames() {
            if (this == TOP_IMPACT) return new String[]{name(), namePrefix, title, "Cut Edit", "anime", "hit", "shake", "jerk", "drag", "glitch", "manga", "аниме", "удар", "тряска", "шейк", "джерк", "драг", "глитч", "манга"};
            if (this == TOP_MONTAGE) return new String[]{name(), namePrefix, title, "Timeline editor", "sequence", "cut",
                    "clips", "crossfade", "transitions", "нарезка", "клипы", "переходы", "склейка"};
            if (this == MATH_BEAT) return new String[]{name(), namePrefix, title, "Beat CHOP", "Tap tempo", "BPM", "темп", "бит"};
            if (this == MATH_SEQUENCER) return new String[]{name(), namePrefix, title, englishTitle(), "Pattern CHOP", "16 steps", "паттерн"};
            if (this == TOP_PARTICLES) return new String[]{name(), namePrefix, title, "Particle SOP", "particlesGpu", "sparks", "искры"};
            if (this == MATH_ANIMATION) return new String[]{name(), namePrefix, title, "Keyframe CHOP",
                    "Animation COMP", "Keyframes", "curve", "ключевые кадры", "ключи", "кривая"};
            return new String[]{name(), namePrefix, title, englishTitle()};
        }

        private String englishTitle() {
            return switch (this) {
                case MATH_TABLE -> "Table · CSV / JSON";
                case TOP_TABLE -> "Data View";
                case AUDIO_BAND -> "Audio Band";
                case MATH_GYRO -> "Gyroscope";
                case MATH_PAD -> "XY Pad";
                case MATH_BEAT, TOP_PARTICLES, TOP_MONTAGE -> namePrefix;
                case MATH_SEQUENCER -> "Step Sequencer";
                case IMAGE, TRANSFORM, OUTPUT, PLUGIN -> namePrefix;
                case MATH_CLAMP, MATH_QUANTIZE, MATH_LOGIC, MATH_COMPARE,
                        MATH_TRIG, MATH_MIX, MATH_RANDOM, MATH_TIMELINE, MATH_ANIMATION -> namePrefix;
                case GEO_BOX, GEO_SPHERE, GEO_PLANE, GEO_CYLINDER, GEO_TORUS, GEO_MERGE -> namePrefix;
                case GEO_TRANSFORM -> "Transform 3D";
                case GEO_COLOR -> "Color";
                case GEO_NULL -> "Null";
                case GEO_SWITCH -> "Switch";
                case GEO_GLB -> "GLB Model";
                case GEO_FIELD -> "Sphere Field";
                case GEO_COPY -> "Copy";
                case GEO_MIRROR -> "Mirror";
                case GEO_ALIGN -> "Align";
                case GEO_GRID -> "Grid";
                case GEO_FLAT_NORMALS -> "Flat Normals";
                case GEO_TRIANGLE_FILTER -> "Triangle Filter";
                case GEO_SUBDIVIDE, GEO_WELD, GEO_REVERSE, GEO_TWIST, GEO_BEND, GEO_TAPER, GEO_SHEAR,
                        GEO_SPHERIZE, GEO_DISK, GEO_CONE, GEO_CAPSULE, GEO_ICOSPHERE, GEO_SUPERELLIPSOID -> namePrefix;
                case GEO_RENDER -> "Render 3D";
                default -> title;
            };
        }

        public Category category() {
            switch (this) {
                case MATH_PYTHON: case MATH_GYRO: case MATH_TABLE: case MATH_PAD: case MATH_BEAT: case MATH_SEQUENCER:
                case MATH_CONSTANT: case MATH_NULL: case MATH_OP: case LFO: case MATH_RANGE:
                case MATH_CLAMP: case MATH_QUANTIZE: case MATH_LOGIC: case MATH_COMPARE:
                case MATH_TRIG: case MATH_MIX: case MATH_RANDOM: case MATH_TIMELINE: case MATH_ANIMATION:
                    return Category.MATH;
                case AUDIO_BAND: case AUDIO_IN: case AUDIO_FILE: case AUDIO_ANALYZE: case AUDIO_OUT:
                case AUDIO_NULL: case AUDIO_COUNT: case AUDIO_LFO:
                    return Category.AUDIO;
                case GEO_BOX: case GEO_SPHERE: case GEO_PLANE: case GEO_CYLINDER: case GEO_TORUS:
                case GEO_GLB: case GEO_FIELD: case GEO_TRANSFORM: case GEO_MERGE: case GEO_COLOR: case GEO_NULL:
                case GEO_SWITCH: case GEO_COPY: case GEO_MIRROR: case GEO_ALIGN:
                case GEO_SUBDIVIDE: case GEO_WELD: case GEO_FLAT_NORMALS: case GEO_REVERSE: case GEO_TRIANGLE_FILTER:
                case GEO_TWIST: case GEO_BEND: case GEO_TAPER: case GEO_SHEAR: case GEO_SPHERIZE:
                case GEO_GRID: case GEO_DISK: case GEO_CONE: case GEO_CAPSULE: case GEO_ICOSPHERE: case GEO_SUPERELLIPSOID:
                    return Category.GEO;
                default:
                    return Category.TOP;
            }
        }

        public Category inputCategory(int port) {
            if (port < 0 || port >= inputs) return null;
            if (this == GEO_RENDER || this == TOP_DEPTH) return Category.GEO;
            if (this == TOP_CHOP_TO || this == TOP_TABLE || this == TOP_PARTICLES) return Category.MATH;
            return category();
        }

        boolean isBuiltInShader() { return this == GLSL || this == TOP_GLSL_MULTI; }

        boolean usesText() { return this==MATH_PYTHON||this==MATH_TABLE||this==TOP_TABLE||isBuiltInShader() || this == TEXT || this == PLUGIN
                || this == TOP_VIDEO_STREAM_IN || this == TOP_WEB_RENDER; }

        public boolean isMediaFile() { return isSource() || this == AUDIO_FILE; }

        public boolean hasSpectrumChannels() {
            return this == AUDIO_IN || this == AUDIO_FILE || this == AUDIO_ANALYZE || this == AUDIO_NULL;
        }

        public boolean hasExtraScalarChannels() {
            return switch (this) {
                case MATH_PYTHON, MATH_GYRO, MATH_TABLE, MATH_BEAT, MATH_SEQUENCER, MATH_CONSTANT, MATH_NULL, MATH_OP, MATH_RANGE, MATH_CLAMP, MATH_QUANTIZE,
                        MATH_LOGIC, MATH_COMPARE, MATH_TRIG, MATH_MIX -> true;
                default -> false;
            };
        }

        int signalChannelCount() {
            if (!category().isNumeric() || this == AUDIO_OUT) return 0;
            if (hasExtraScalarChannels() || hasSpectrumChannels()) return 6;
            return this == MATH_PAD ? 2 : this == MATH_TIMELINE ? 4 : 1;
        }

        public int channelIndex(String channel) {
            int count = signalChannelCount();
            if (channel == null || count == 0) return -1;
            switch (channel.trim().toLowerCase(Locale.ROOT)) {
                case "pitch": return this==MATH_GYRO?0:-1;
                case "roll": return this==MATH_GYRO?1:-1;
                case "yaw": return this==MATH_GYRO?2:-1;
                case "wx": return this==MATH_GYRO?3:-1;
                case "wy": return this==MATH_GYRO?4:-1;
                case "wz": return this==MATH_GYRO?5:-1;
                case "x": return this==MATH_PAD?0:-1;
                case "y": return this==MATH_PAD?1:-1;
                case "chan1": case "value": return 0;
                case "chan2": return count >= 2 ? 1 : -1;
                case "chan3": return count >= 3 ? 2 : -1;
                case "chan4": return count >= 4 ? 3 : -1;
                case "chan5": return count >= 5 ? 4 : -1;
                case "chan6": return count >= 6 ? 5 : -1;
                case "beats": return this == MATH_BEAT ? 0 : -1;
                case "pulse": return this == MATH_BEAT ? 2 : -1;
                case "count": return this == MATH_BEAT ? 3 : this == AUDIO_COUNT ? 0 : -1;
                case "bar": return this == MATH_BEAT ? 4 : -1;
                case "accent": return this == MATH_BEAT ? 5 : -1;
                case "index": return this == MATH_SEQUENCER ? 1 : -1;
                case "gate": return this == MATH_SEQUENCER ? 3 : -1;
                case "raw": return this == MATH_SEQUENCER ? 4 : -1;
                case "cycle": return this == MATH_SEQUENCER ? 5 : -1;
                case "seconds": return this == MATH_TIMELINE ? 0 : -1;
                case "frame": return this == MATH_TIMELINE ? 1 : -1;
                case "phase": return this == MATH_BEAT ? 1 : this == MATH_TIMELINE || this == MATH_SEQUENCER ? 2 : -1;
                case "milliseconds": return this == MATH_TIMELINE ? 3 : -1;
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
        PythonTake take;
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
        float[] padOverride;
        private AnimationCurve curve;
        private Montage montage;
        private final float[] common = {0, 0, 0, 0, 1, 1};

        private Node(String id, Type type, float x, float y) {
            this(id, type, x, y, null);
        }

        private Node(String id, Type type, float x, float y, NodePlugin plugin) {
            this.id = id;
            this.type = type;
            this.plugin = plugin;
            this.x = canvasCoordinate(x);
            if (type == Type.MATH_ANIMATION) curve = AnimationCurve.DEFAULT;
            if (type == Type.TOP_MONTAGE) montage = Montage.DEFAULT;
            this.y = canvasCoordinate(y);
            extraInputs = new String[Math.max(0, inputCount() - 1)];
            text = type == Type.MATH_PYTHON ? Python.DEFAULT : plugin != null ? plugin.fragment()
                    : type == Type.TEXT ? "TouchSensor" : type.isBuiltInShader() ? TopShader.DEFAULT : "";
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

        public Category inputCategory(int port) {
            if (port < 0 || port >= inputCount()) return null;
            return plugin == null ? type.inputCategory(port) : Category.TOP;
        }

        public String inputLabel(int port) {
            if (type == Type.TOP_MONTAGE && port >= 0 && port < Montage.PORTS) return String.valueOf((char) ('A' + port));
            if (type == Type.MATH_SEQUENCER && port == 0) return tr("Beats", "Доли");
            if (type == Type.TOP_PARTICLES && port == 0) return tr("Drive", "Энергия");
            if(type==Type.GEO_FIELD)return port==0?tr("Objects","Объекты"):tr("Field center","Центр поля");
            if (type == Type.MATH_TABLE && port == 0) return tr("Row","Строка");
            if (type == Type.TOP_TABLE && port == 0) return tr("Table or row","Таблица или строка");
            if (type == Type.MATH_ANIMATION && port == 0) return tr("Index", "Позиция");
            if (plugin != null) return plugin.displayInputLabel(port);
            if ((type == Type.GEO_RENDER || type == Type.TOP_DEPTH) && port == 0) return tr("Geometry", "Геометрия");
            if (type == Type.TOP_CHOP_TO && port == 0) return tr("Channels", "Каналы");
            if (type == Type.TOP_CUBE_MAP && port >= 0 && port < 6) {
                return (port % 2 == 0 ? "+" : "−") + "XYZ".charAt(port / 2);
            }
            if (type == Type.TOP_REMAP) return port == 0 ? tr("Image", "Изображение") : tr("UV map", "UV-карта");
            if (type == Type.TOP_GLSL_MULTI) return "uTexture" + port;
            if (type == Type.MATH_MIX && port == 2) return tr("Amount of B", "Доля B");
            if (type == Type.MATH_MIX || type == Type.MATH_COMPARE || type == Type.MATH_LOGIC) {
                if (port == 0) return "A";
                if (port == 1) return "B";
            }
            return tr("Input ", "Вход ") + (port + 1);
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
            return type != Type.OUTPUT && type != Type.AUDIO_OUT && type != Type.SCREEN_OUT
                    && type != Type.TOP_MOVIE_FILE_OUT && type != Type.TOP_VIDEO_STREAM_OUT;
        }

        public String name() {
            return name;
        }

        public String title() {
            return plugin == null ? type.title() : plugin.displayName();
        }

        public float value(int index) {
            return values[index];
        }

        public void setValue(int index, float value) {
            values[index] = finite(value, parameters().get(index).defaultValue);
        }

        AnimationCurve curve() { return curve; }

        Montage montage() { return montage; }
        void setMontage(Montage edit) {
            if (type != Type.TOP_MONTAGE) throw new IllegalStateException("Only Montage has clips");
            montage = Objects.requireNonNull(edit);
        }

        void setCurve(AnimationCurve curve) {
            if (type != Type.MATH_ANIMATION) throw new IllegalStateException("Only Animation has keyframes");
            this.curve = Objects.requireNonNull(curve);
        }

        public void resetParameters() {
            if (type == Type.MATH_ANIMATION) curve = AnimationCurve.DEFAULT;
            if (type == Type.TOP_MONTAGE) montage = Montage.DEFAULT;
            List<Parameter> controls = parameters();
            for (int index = 0; index < values.length; index++) {
                values[index] = controls.get(index).defaultValue;
            }
            if(type==Type.MATH_PYTHON){
                take=null;
                System.arraycopy(Python.defaults(text),0,values,0,6);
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

        boolean hasEditedParameters() {
            for (int index = 0; index < values.length; index++) {
                if (values[index] != parameters().get(index).defaultValue) return true;
            }
            return false;
        }
    }

    private static float canvasCoordinate(float value) {
        return Math.max(-MAX_NODE_COORDINATE, Math.min(MAX_NODE_COORDINATE, finite(value, 0f)));
    }

    public static final class Step {
        private static final double MAX_TRANSLATION = Float.MAX_VALUE / 8d;

        public final Type type;
        private final float[] values;
        private final NodePlugin plugin;
        final AnimationCurve curve;
        final Montage montage;

        Step(Node node) {
            type = node.type;
            plugin = node.plugin;
            curve = node.curve;
            montage = node.montage;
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
            if(node.padOverride!=null&&type==Type.MATH_PAD){
                values[0]=node.padOverride[0];values[1]=node.padOverride[1];
            }
        }

        private Step(Step source, float[] values) {
            type = source.type;
            this.values = values.clone();
            plugin = source.plugin;
            curve = source.curve;
            montage = source.montage;
        }

        public int valueCount() { return values.length; }

        public NodePlugin plugin() { return plugin; }

        Step withValues(float[] changed) { return new Step(this, changed); }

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
            return type == step.type && Objects.equals(plugin, step.plugin) && Objects.equals(curve, step.curve)
                    && Objects.equals(montage, step.montage) && Arrays.equals(values, step.values);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, plugin, curve, montage, Arrays.hashCode(values));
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
        if (type == Type.PLUGIN) throw new IllegalArgumentException(tr("A plugin manifest is required", "Нужно описание плагина"));
        Node node = new Node(UUID.randomUUID().toString(), type, x, y);
        return addNamedNode(node);
    }

    public Node addPlugin(NodePlugin plugin, float x, float y) {
        Objects.requireNonNull(plugin);
        Node node = new Node(UUID.randomUUID().toString(), Type.PLUGIN, x, y, plugin);
        return addNamedNode(node);
    }

    /** A parallel branch keeps the same upstream sources. Outputs and live sessions stay untouched. */
    Node duplicate(String id, float x, float y) {
        Node src = find(id);
        if (src == null) return null;
        Node copy = new Node(UUID.randomUUID().toString(), src.type, x, y, src.plugin);
        copy.uri = src.uri;
        copy.label = src.label;
        copy.text = src.text;
        copy.take = src.take;
        copy.referenceId = src.referenceId;
        copy.inputId = src.inputId;
        System.arraycopy(src.extraInputs, 0, copy.extraInputs, 0, src.extraInputs.length);
        System.arraycopy(src.values, 0, copy.values, 0, src.values.length);
        System.arraycopy(src.common, 0, copy.common, 0, src.common.length);
        copy.expressions.putAll(src.expressions);
        copy.bindingAdjustments.putAll(src.bindingAdjustments);
        copy.curve = src.curve;
        copy.montage = src.montage;
        if (src.type == Type.TRANSFORM) {
            copy.scale = src.scale;
            copy.rotation = src.rotation;
            copy.offsetX = src.offsetX;
            copy.offsetY = src.offsetY;
            copy.scaleX = src.scaleX;
            copy.scaleY = src.scaleY;
            copy.pivotX = src.pivotX;
            copy.pivotY = src.pivotY;
            copy.sampling = src.sampling;
            copy.transformOrder = src.transformOrder;
            copy.translateUnit = src.translateUnit;
            copy.pivotUnit = src.pivotUnit;
            copy.growPixels = src.growPixels;
            copy.transformExtend = src.transformExtend;
            copy.backgroundR = src.backgroundR;
            copy.backgroundG = src.backgroundG;
            copy.backgroundB = src.backgroundB;
            copy.backgroundA = src.backgroundA;
        }
        String prefix = src.name.replaceFirst("[0-9]+$", "");
        if (prefix.isEmpty()) prefix = src.type.namePrefix;
        // Avoid reviving unrelated, dangling references to a previously deleted node.
        Set<String> reserved = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Node node : nodes) {
            for (String expression : node.expressions.values()) {
                for (ChannelExpression.Reference ref : ChannelExpression.parse(expression).references()) {
                    reserved.add(ref.node.trim());
                }
            }
        }
        int suffix = 2;
        String name = prefix + suffix;
        while (nodesByName.containsKey(name) || reserved.contains(name)) name = prefix + ++suffix;
        insert(copy);
        setName(copy, name);
        return copy;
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
        while (nodesByName.containsKey(candidate) || bindingNameError(node, candidate) != null) {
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
            return tr("Node not found", "Нода не найдена");
        }
        if (name == null || name.trim().isEmpty()) {
            return tr("Enter a node name", "Введи имя ноды");
        }
        Node owningName = findByName(name);
        if (owningName != null && owningName != node) {
            return tr("This name is already in use", "Это имя уже используется");
        }
        return bindingNameError(node, name.trim());
    }

    private String bindingNameError(Node source, String replacement) {
        String previous = source.name;
        if (replacement.equals(previous)) return null;
        boolean claimsNewName = !replacement.equalsIgnoreCase(previous);
        for (Node target : nodes) {
            for (String binding : target.expressions.values()) {
                ChannelExpression expression = ChannelExpression.parse(binding);
                boolean rewrite = false;
                for (ChannelExpression.Reference reference : expression.references()) {
                    String name = reference.node.trim();
                    if (claimsNewName && name.equalsIgnoreCase(replacement) && !canBindFrom(target, source)) {
                        return tr("This name would invalidate an existing binding",
                                "Это имя нарушит существующую привязку");
                    }
                    rewrite |= name.equalsIgnoreCase(previous);
                }
                if (rewrite && expression.replacingNode(previous, replacement).length() > ChannelExpression.MAX_LENGTH) {
                    return tr("This name would make an existing expression too long",
                            "С таким именем существующая формула станет слишком длинной");
                }
            }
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
            return tr("Connect one node's output to another node's input", "Соедини выход одной ноды со входом другой");
        }
        Category actual = source.type.category();
        Category expected = target.inputCategory(port);
        if (actual != expected && !(actual.isNumeric() && expected.isNumeric())) {
            if (actual.isNumeric()) {
                return tr("Use an expression to bind a numeric channel to a parameter",
                        "Числовой канал подключается к параметру через формулу");
            }
            if (expected == Category.GEO) {
                return tr("This input needs a GEO output", "К этому входу подключается выход GEO");
            }
            if (actual == Category.GEO) {
                return tr("Connect GEO to a GEO input or Render 3D", "Подключите GEO ко входу GEO или Render 3D");
            }
            return tr("A TOP image cannot feed a numeric input", "Изображение TOP нельзя подключить к числовому входу");
        }
        return depends(source, target, new HashSet<>()) ? tr("This connection creates a cycle", "Связь образует цикл") : null;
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
                && source.type.category().isNumeric() && !depends(source, target, new HashSet<>());
    }

    public boolean bindParameter(String targetId, int index, String sourceId, String channel) {
        Node source = find(sourceId);
        if (source == null || source.type.channelIndex(channel) < 0) return false;
        return setBinding(targetId, index,
                "op('" + quoteReference(source.name()) + "')['" + quoteReference(channel.trim()) + "']");
    }

    /** One edit creates both the source and its binding. Never replace a user formula. */
    Node animateParameter(Node target, int index, int frame, float x, float y) {
        if (target == null || find(target.id) != target || !target.supportsBinding(index)
                || target.binding(index) != null) return null;
        boolean discrete = target.type == Type.TRANSFORM
                ? (index >= 8 && index <= 11) || index == 13
                : target.parameters().get(index).choices.length != 0;
        AnimationCurve curve = AnimationCurve.single(frame, new Step(target).value(index),
                discrete ? AnimationCurve.Shape.HOLD : AnimationCurve.Shape.SMOOTH);
        Node source = add(Type.MATH_ANIMATION, x, y);
        source.setCurve(curve);
        if (!bindParameter(target.id, index, source.id, "chan1")) {
            remove(source.id);
            return null;
        }
        target.bindingAdjustments.remove(index);
        return source;
    }

    Node boundAnimation(Node target, int index) {
        String expression = target.binding(index);
        if (expression == null) return null;
        Node found = null;
        for (ChannelExpression.Reference reference : ChannelExpression.parse(expression).references()) {
            Node candidate = findByName(reference.node);
            if (candidate == null || candidate.type != Type.MATH_ANIMATION) continue;
            if (found != null && found != candidate) return null;
            found = candidate;
        }
        return found;
    }

    /** Both input axes may be empty or direct time curves, but must remain distinct. */
    boolean canRecordPad(Node pad) {
        if (pad == null || pad.type != Type.MATH_PAD || find(pad.id) != pad) return false;
        Node previous = null;
        for (int axis = 0; axis < 2; axis++) {
            String expression = pad.binding(axis);
            if (expression == null) continue;
            if (pad.bindingGain(axis) != 1 || pad.bindingOffset(axis) != 0) return false;
            String value = expression.trim();
            List<ChannelExpression.Reference> references = ChannelExpression.parse(value).references();
            if (references.size() != 1) return false;
            ChannelExpression.Reference reference = references.get(0);
            if (reference.start != 0 || reference.end != value.length()) return false;
            Node source = findByName(reference.node);
            if (source == null || source.type != Type.MATH_ANIMATION || source.inputId != null
                    || source == previous || source.type.channelIndex(reference.channel) != 0) return false;
            previous = source;
        }
        return true;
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
                && preview.type!=Type.AUDIO_BAND && preview.type != Type.AUDIO_NULL)) return null;
        Node file = audioFileBehind(preview);
        return file == null ? null : audioRoute(file, 1f, false);
    }

    private Node audioFileBehind(Node input) {
        Set<String> visited = new HashSet<>();
        for (Node source = input; source != null && visited.add(source.id); source = find(source.input(0))) {
            if (source.type == Type.AUDIO_FILE) {
                return source.uri == null || source.uri.isEmpty() ? null : source;
            }
            if (source.type != Type.AUDIO_ANALYZE && source.type!=Type.AUDIO_BAND && source.type != Type.MATH_NULL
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
            boolean preferCompute = node.type == Type.VIDEO && EngineOptions.effective().decoder == EngineOptions.SOFTWARE
                    || EngineOptions.effective().mode == EngineOptions.PRECISION && switch (node.type) {
                        case BLUR, INVERT, LEVEL, PIXELATE, TRANSFORM, EDGE_DETECT,
                                THRESHOLD, HSV_ADJUST, CHROMA_KEY -> true;
                        default -> false;
                    };
            if (preferCompute || node.type.advanced() || node.hasCommon() || !node.expressions.isEmpty()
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

    JSONArray scripts = new JSONArray();

    public String toJson() {
        try {
            JSONObject document = new JSONObject();
            document.put("version", 9);
            if (scripts.length()>0) document.put("scripts",scripts);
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
                if (node.take != null) saved.put("pythonBake",node.take.json());
                if (node.curve != null) saved.put("keys", node.curve.toJson());
                if (node.montage != null) saved.put("clips", node.montage.toJson());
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
                } else if (node.type.usesText()) {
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
            if (saved.optJSONArray("scripts")!=null) document.scripts = saved.optJSONArray("scripts");
            long pythonSamples = 0;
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
                if (type == Type.MATH_ANIMATION && record.has("keys")) {
                    try {
                        node.setCurve(AnimationCurve.parse(record.opt("keys")));
                    } catch (IllegalArgumentException ignored) {
                        // Keep the node and its connections in a damaged local save. TextProject
                        // validates external imports before they reach this recovery path.
                    }
                }
                if (type == Type.TOP_MONTAGE && record.has("clips")) {
                    try { node.setMontage(Montage.parse(record.opt("clips"))); }
                    catch (IllegalArgumentException invalid) { /* Keep connections during local recovery. */ }
                }
                if (graphVersion < 9) applyLegacyDefaults(node);
                if (type.isMediaFile()||type==Type.GEO_GLB) {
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
                if (type.usesText() && record.has("text")) {
                    node.text = record.optString("text", node.text);
                    if(type==Type.TOP_TABLE||type==Type.MATH_TABLE)DataTable.of(node.text);
                    if (type==Type.MATH_PYTHON) {
                        // A hand-written JSON project may specify only the script or a partial values array.
                        float[] initial=Python.defaults(node.text);
                        for(int k=0;k<initial.length;k++)if(savedValues==null||savedValues.isNull(k))
                            node.setValue(k,initial[k]);
                        if(record.has("pythonBake")) {
                            JSONObject baked=record.getJSONObject("pythonBake");
                            pythonSamples+=baked.getInt("frames");
                            if (pythonSamples>PythonTake.MAX) throw Timeline.invalid();
                            node.take=PythonTake.parse(baked);
                        }
                    }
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
