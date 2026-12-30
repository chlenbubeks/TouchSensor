package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

/** Short descriptions displayed in the node picker. */
final class NodeHelp {
    private NodeHelp() { }

    static String description(GraphDocument.Type type) {
        return switch (type) {
            case TOP_IMPACT -> tr("Create camera hits, anime speed lines, glitch and light effects. Animate Envelope and Phase or use Cut Edit in Timeline.",
                    "Добавляет удары камеры, лучи скорости, глитч и световые эффекты. Анимируй огибающую и фазу или открой Cut Edit в Timeline.");
            case TOP_REGION -> tr("Blur, pixelate, cover, magnify or outline a region, or dim its surroundings.",
                    "Для выбранной области применяет размытие, мозаику, лупу, обводку или затемнение фона.");
            case TOP_BALANCE -> tr("Adjust exposure, white balance, shadows and highlights. Automatic controls measure each frame.",
                    "Корректирует экспозицию, баланс белого, тени и света. Автоматика измеряет каждый кадр.");
            case TOP_CLEANUP -> tr("Reduce luma or chroma noise while preserving edges, or increase local contrast.",
                    "Снижает шум яркости и цвета с учётом границ или усиливает местный контраст.");
            case TOP_HUE_RANGE -> tr("Isolate a color range or shift its hue with adjustable falloff.",
                    "Оставляет только выбранный цвет или меняет его тон с мягкими границами диапазона.");
            case TOP_MOTION_BLUR -> tr("Simulate directional, zoom, spin or tilt-shift blur on a single frame.",
                    "Имитирует направленное, радиальное, вращательное размытие или полоску резкости на одном кадре.");
            case TOP_CARD -> tr("Fit footage inside a rounded frame with transparent, solid or blurred surroundings.",
                    "Вписывает видео в рамку с прозрачным, однотонным или размытым фоном.");
            case TOP_MATTE_BARS -> tr("Add aspect-ratio bars or a soft shaded area behind captions.",
                    "Накладывает кинематографические полосы или плавное затемнение под титры.");
            case TOP_CAMERA_MOVE -> tr("Simulate a push-in, pan and handheld shake. Auto crop keeps the frame filled.",
                    "Имитирует наезд, панораму и дрожание камеры. Автокадрирование убирает пустые края.");
            case TOP_ADD -> tr("Adds the color values of two images.",
                    "Складывает значения цветов двух изображений.");
            case TOP_ANALYZE -> tr("Reduces the selected channel to one pixel with average, minimum, maximum, or sum.",
                    "Сворачивает выбранный канал в один пиксель со средним, минимумом, максимумом или суммой.");
            case TOP_ANTI_ALIAS -> tr("Softens visible stair-stepping along high-contrast edges.",
                    "Сглаживает ступеньки на контрастных границах.");
            case TOP_CHANNEL_MIX -> tr("Combines the RGBA channels using a 4 × 4 matrix and offsets.",
                    "Смешивает каналы RGBA по матрице 4 × 4 и применяет смещения.");
            case TOP_CHOP_TO -> tr("Turns MATH or AUDIO channel values into a grayscale strip, bars, or RGB/RGBA pixel groups.",
                    "Представляет значения каналов MATH или AUDIO в виде полосы, столбцов или пикселей RGB/RGBA.");
            case TOP_CONVOLVE -> tr("Applies an editable 3 × 3 kernel to neighboring pixels.",
                    "Применяет настраиваемое ядро 3 × 3 к соседним пикселям.");
            case TOP_CUBE_MAP -> tr("Packs six picture inputs into a 3 × 2 atlas in signed axis order.",
                    "Собирает шесть граней в атлас 3 × 2 в порядке осей со знаками.");
            case TOP_DEPTH -> tr("Renders a GEO scene as linear grayscale camera depth.",
                    "Рендерит сцену GEO в линейную карту глубины камеры.");
            case TOP_DIFFERENCE -> tr("Displays absolute color differences while keeping areas uncovered by both inputs transparent.",
                    "Показывает абсолютную разницу цветов. Области, прозрачные в обоих входах, остаются прозрачными.");
            case TOP_EMBOSS -> tr("Creates directional relief from local luminance differences.",
                    "Создаёт направленный рельеф по изменению яркости.");
            case TOP_FUNCTION -> tr("Evaluates a mathematical function independently on each RGB channel.",
                    "Вычисляет математическую функцию отдельно для каждого канала RGB.");
            case TOP_GLSL_MULTI -> tr("Runs a fragment shader with eight addressable texture inputs.",
                    "Выполняет фрагментный шейдер с восемью отдельными входами текстур.");
            case TOP_HSV_TO_RGB -> tr("Converts three channels encoded as HSV into RGB.",
                    "Преобразует три канала в кодировке HSV в RGB.");
            case TOP_LAYER_MIX -> tr("Stacks up to four inputs with independent opacities. Input 1 is in front.",
                    "Накладывает до четырёх входов с отдельной непрозрачностью. Вход 1 находится сверху.");
            case TOP_LAYOUT -> tr("Places up to four inputs in fixed cells in the project frame.",
                    "Располагает до четырёх входов по фиксированным ячейкам в кадре проекта.");
            case TOP_LIMIT -> tr("Limits or repeats color values within a chosen range.",
                    "Ограничивает или повторяет значения цветов в выбранном диапазоне.");
            case TOP_LUMA_LEVEL -> tr("Adjusts luminance brightness, contrast, and gamma.",
                    "Меняет яркость, контраст и гамму по светимости.");
            case TOP_MATH -> tr("Combines RGB values with a second image or a constant.",
                    "Выполняет операции с RGB другого изображения или с константой.");
            case TOP_MOVIE_FILE_OUT -> tr("Sends its input to the project video exporter.",
                    "Отправляет изображение на входе в экспорт видео проекта.");
            case TOP_MULTIPLY -> tr("Multiplies normalized color values from the two inputs.",
                    "Перемножает нормализованные значения цветов двух входов.");
            case TOP_NORMAL_MAP -> tr("Creates RGB surface normals from changes in input luminance.",
                    "Создаёт нормали RGB по изменению яркости входа.");
            case TOP_OVER -> tr("Composites the first image over the second with alpha.",
                    "Накладывает первое изображение поверх второго с учётом альфы.");
            case TOP_PROJECTION -> tr("Converts a panoramic image to fisheye, or a cube atlas to a panoramic image.",
                    "Преобразует панораму в рыбий глаз или атлас куба в панораму.");
            case TOP_REMAP -> tr("Samples the first input using coordinates from red and green in the second.",
                    "Считывает первый вход по координатам из красного и зелёного каналов второго.");
            case TOP_REORDER -> tr("Picks each output channel from either input or a constant.",
                    "Выбирает каждый выходной канал из любого входа или из константы.");
            case TOP_RGB_TO_HSV -> tr("Stores hue, saturation, and value in the output RGB channels.",
                    "Записывает оттенок, насыщенность и яркость в каналы RGB на выходе.");
            case TOP_SCREEN -> tr("Applies the Screen blend mode to two images.",
                    "Применяет режим наложения Screen к двум изображениям.");
            case TOP_SCREEN_GRAB -> tr("Captures one Android screen image after permission and a short delay.",
                    "Сохраняет один кадр экрана Android после разрешения и короткой задержки.");
            case TOP_SPECTRUM -> tr("Shows centered 2D Fourier magnitude of image luminance.",
                    "Показывает центрированный двумерный спектр Фурье яркости изображения.");
            case TOP_SSAO -> tr("Estimates ambient occlusion from a grayscale depth input.",
                    "Оценивает затенение по карте глубины в оттенках серого.");
            case TOP_SUBTRACT -> tr("Subtracts the second image’s colors from the first while keeping the first image’s alpha.",
                    "Вычитает цвета второго изображения из первого с сохранением альфа-канала первого входа.");
            case TOP_TONE_MAP -> tr("Adjusts exposure and applies a tone mapping curve to RGB.",
                    "Меняет экспозицию и применяет кривую тонального отображения к RGB.");
            case TOP_VIDEO_STREAM_IN -> tr("Reads MJPEG frames from an HTTP or HTTPS address.",
                    "Читает кадры MJPEG с адреса HTTP или HTTPS.");
            case TOP_VIDEO_STREAM_OUT -> tr("Publishes the input as an MJPEG stream on this device.",
                    "Публикует вход как поток MJPEG на этом устройстве.");
            case TOP_WEB_RENDER -> tr("Renders an HTTPS webpage as a TOP texture with optional JavaScript.",
                    "Рендерит страницу HTTPS как текстуру TOP с возможностью включить JavaScript.");
            case VIDEO -> tr("Reads frames from a video file using the timeline, playback controls, or a fixed position.",
                    "Читает кадры видеофайла по таймлайну, с настройками воспроизведения или из заданной позиции.");
            case IMAGE -> tr("Loads a still image as a texture.", "Загружает изображение как текстуру.");
            case TRANSFORM -> tr("Moves, scales, and rotates an image around an adjustable pivot.",
                    "Перемещает, масштабирует и поворачивает изображение вокруг заданной опорной точки.");
            case OUTPUT -> tr("Marks the final image in a graph for preview or export.",
                    "Обозначает итоговое изображение графа для предпросмотра или экспорта.");
            case BLOB_TRACK -> tr("Tracks bright or dark regions across frames and marks them with boxes or center points.",
                    "Отслеживает светлые или тёмные области между кадрами и отмечает их рамками или точками в центре.");
            case CHROMA_KEY -> tr("Makes pixels near a selected hue transparent to remove a colored background.",
                    "Делает пиксели близкого оттенка прозрачными, чтобы убрать цветной фон.");
            case BLUR -> tr("Softens an image by blurring neighboring pixels.",
                    "Сглаживает изображение, размывая соседние пиксели.");
            case LEVEL -> tr("Remaps brightness and adjusts black and white levels, gamma, and contrast.",
                    "Меняет яркость, уровни чёрного и белого, гамму и контраст.");
            case HSV_ADJUST -> tr("Adjusts the hue, saturation, and value of the input colors.",
                    "Меняет оттенок, насыщенность и яркость цветов изображения.");
            case INVERT -> tr("Inverts selected color or alpha channels.", "Инвертирует выбранные цветовые каналы или альфа-канал.");
            case EDGE_DETECT -> tr("Draws edges where neighboring pixels differ in brightness.",
                    "Рисует контуры там, где соседние пиксели различаются по яркости.");
            case PIXELATE -> tr("Makes an image look blocky using adjustable pixel blocks.",
                    "Разбивает изображение на крупные блоки с настраиваемым размером.");
            case MIRROR -> tr("Reflects parts of the image across adjustable axes to create symmetry.",
                    "Отражает части изображения относительно настраиваемых осей, создавая симметрию.");
            case THRESHOLD -> tr("Compares a channel against a threshold to build a mask or update transparency.",
                    "Сравнивает выбранный канал с порогом, чтобы создать маску или изменить прозрачность.");
            case NULL -> tr("Passes its input texture through as a named point in the graph.",
                    "Передаёт входную текстуру дальше и служит именованной точкой в графе.");
            case COMPOSITE -> tr("Combines up to four textures using blend modes such as Over, Add, or Multiply.",
                    "Объединяет до четырёх текстур в режимах наложения, сложения, умножения и других.");
            case SWITCH -> tr("Selects one of up to four inputs by index, with optional interpolation between inputs.",
                    "Выбирает один из четырёх входов по индексу и может плавно смешивать соседние входы.");
            case SELECT -> tr("Reads a texture from a named TOP node without drawing a wire to it.",
                    "Получает текстуру выбранной TOP-ноды по имени без провода.");
            case CACHE -> tr("Stores recent input frames so you can retrieve older frames by index.",
                    "Хранит последние входные кадры и позволяет выбрать прошлый кадр по индексу.");
            case FEEDBACK -> tr("Reuses and transforms a previous frame to create trails or feedback loops.",
                    "Переиспользует и преобразует прошлый кадр для шлейфов и петель обратной связи.");
            case TIME_MACHINE -> tr("Uses a delay map to sample different parts of an image from different points in its frame history.",
                    "По карте задержки берёт разные участки изображения из разных кадров истории.");
            case DISPLACE -> tr("Warps an image by shifting pixels according to a second texture.",
                    "Искажает изображение, смещая пиксели по карте из второй текстуры.");
            case NOISE -> tr("Generates procedural noise with adjustable scale, detail, and animation.",
                    "Генерирует процедурный шум с настраиваемым масштабом, детализацией и анимацией.");
            case RAMP -> tr("Generates a color gradient in a linear, radial, angular, or diamond shape.",
                    "Создаёт линейный, радиальный, угловой или ромбовидный цветовой градиент.");
            case CONSTANT -> tr("Fills an entire texture with one color and alpha value.",
                    "Заполняет текстуру одним цветом с заданной прозрачностью.");
            case CIRCLE -> tr("Draws a circle or ellipse with adjustable position, size, and color.",
                    "Рисует круг или эллипс с заданными положением, размером и цветом.");
            case RECTANGLE -> tr("Draws a rectangle with adjustable size, color, and corner rounding.",
                    "Рисует прямоугольник с заданным размером, цветом и скруглением углов.");
            case TEXT -> tr("Draws text into a texture with adjustable layout and styling.",
                    "Рисует текст на текстуре с настраиваемым оформлением и расположением.");
            case CROP -> tr("Cuts away parts of an image using adjustable margins on each side.",
                    "Обрезает изображение по заданным отступам с каждой стороны.");
            case FIT -> tr("Fits an image inside a target canvas using modes such as Contain, Cover, or Stretch.",
                    "Укладывает изображение в заданный холст с подгонкой, заполнением или растяжением.");
            case FLIP -> tr("Flips the entire image horizontally, vertically, or both.",
                    "Переворачивает всё изображение по горизонтали, вертикали или обеим осям.");
            case RESOLUTION -> tr("Changes the texture resolution using a selected scaling filter.",
                    "Меняет разрешение текстуры с выбранным фильтром масштабирования.");
            case TILE -> tr("Repeats a texture across the canvas to make a pattern.",
                    "Повторяет текстуру по всему холсту, создавая узор.");
            case CORNER_PIN -> tr("Maps an image onto a quadrilateral by moving its four corners independently.",
                    "Вписывает изображение в четырёхугольник, позволяя двигать каждый угол отдельно.");
            case LENS_DISTORT -> tr("Applies radial and tangential warping to mimic or correct lens distortion.",
                    "Применяет радиальное и тангенциальное искажение, чтобы имитировать или исправить эффект объектива.");
            case BLOOM -> tr("Spreads light from bright pixels to produce a soft glow.",
                    "Размывает свет вокруг ярких пикселей, создавая мягкое свечение.");
            case LUMA_BLUR -> tr("Varies blur strength across the image using the brightness of a control texture.",
                    "Меняет силу размытия по изображению в зависимости от яркости управляющей текстуры.");
            case MONOCHROME -> tr("Converts an image to a single tone using a selected channel or channel mix.",
                    "Делает изображение однотонным по выбранному каналу или смеси каналов.");
            case RGB_KEY -> tr("Isolates pixels close to a target RGB color to create transparency or a mask.",
                    "Выделяет пиксели, близкие к заданному цвету RGB, чтобы создать прозрачность или маску.");
            case MATTE -> tr("Uses a mask to control foreground transparency and optionally reveal a background.",
                    "Управляет прозрачностью переднего плана по маске и может показывать фон под ним.");
            case LOOKUP -> tr("Remaps image channels by sampling colors from a lookup texture.",
                    "Преобразует каналы изображения, подбирая цвета из текстуры-таблицы.");
            case OPTICAL_FLOW -> tr("Estimates pixel movement between frames and shows its direction or strength.",
                    "Оценивает движение между кадрами и показывает его направление или величину.");
            case SLOPE -> tr("Measures changes between neighboring pixels to produce gradients or a normal map.",
                    "Вычисляет разницу между соседними пикселями для получения градиентов или карты нормалей.");
            case GLSL -> tr("Runs a custom fragment shader with up to four texture inputs.",
                    "Выполняет пользовательский фрагментный шейдер с поддержкой до четырёх текстурных входов.");
            case TEXTURE_3D -> tr("Stacks frames into a volume and shows a slice along one of its planes.",
                    "Складывает кадры в объёмную текстуру и показывает срез по выбранной плоскости.");
            case DEVICE_IN -> tr("Supplies live video from the front or rear camera after permission is granted.",
                    "Передаёт видео с передней или задней камеры после получения разрешения.");
            case CHECKERBOARD -> tr("Generates alternating tiles with independent RGBA colors, rows, columns, and offsets.",
                    "Генерирует шахматный узор с двумя цветами RGBA, настройками числа клеток и смещения.");
            case GRID -> tr("Draws a grid with adjustable spacing, line width, and separate colors for the lines and background.",
                    "Рисует сетку с настраиваемым числом ячеек, толщиной линий и отдельными цветами линий и фона.");
            case KALEIDOSCOPE -> tr("Reflects the input around a point to build a circular pattern with repeating sectors.",
                    "Отражает входное изображение вокруг точки и создаёт круговой узор из повторяющихся секторов.");
            case SHARPEN -> tr("Makes details more distinct while preserving the original transparency.",
                    "Повышает резкость деталей и сохраняет исходную прозрачность.");
            case CHANNEL_SHUFFLE -> tr("Builds an RGBA texture by picking each output channel from either input or a constant.",
                    "Собирает RGBA-текстуру, выбирая каждый выходной канал из одного из двух входов или константы.");
            case POSTERIZE -> tr("Reduces the number of color or brightness levels with adjustable blend, while preserving alpha.",
                    "Сокращает число уровней цвета или яркости с настройкой смешивания и сохраняет альфа-канал.");
            case ALPHA_LEVELS -> tr("Adjusts gain and bias for alpha, optionally inverts it, or shows it as a grayscale matte.",
                    "Усиливает и смещает альфа-канал, может инвертировать его или вывести как серую маску.");
            case GEO_BOX -> tr("Creates a 3D box with independent width, height, and depth.",
                    "Создаёт объёмный параллелепипед с отдельными настройками ширины, высоты и глубины.");
            case GEO_SPHERE -> tr("Creates a sphere. Latitude and longitude control how many polygons it has.",
                    "Создаёт сферу. Число сегментов по широте и долготе определяет детализацию.");
            case GEO_PLANE -> tr("Creates a flat surface in the XZ plane. Use Transform 3D to move or tilt it.",
                    "Создаёт плоскую поверхность в плоскости XZ. Наклон и положение задаются в Transform 3D.");
            case GEO_CYLINDER -> tr("Creates a cylinder with adjustable radius, height, segments, and caps.",
                    "Создаёт цилиндр с настраиваемыми радиусом, высотой, числом сегментов и крышками.");
            case GEO_TORUS -> tr("Creates a ring with separate radii for the ring and its tube.",
                    "Создаёт кольцо с отдельными радиусами кольца и его трубки.");
            case GEO_TRANSFORM -> tr("Moves, rotates, and scales a 3D mesh or an entire group.",
                    "Перемещает, поворачивает и масштабирует 3D-модель или целую группу.");
            case GEO_MERGE -> tr("Combines up to four geometry inputs into a single scene.",
                    "Объединяет до четырёх входов GEO в одну сцену.");
            case GEO_COLOR -> tr("Applies a solid RGB material to the connected geometry.",
                    "Назначает подключённой геометрии однотонный материал RGB.");
            case GEO_NULL -> tr("Passes geometry through unchanged so you can reuse a named point in the graph.",
                    "Передаёт геометрию дальше и служит именованной точкой в графе.");
            case GEO_SWITCH -> tr("Selects one of the four geometry inputs by index. An empty input produces an empty scene.",
                    "Выбирает один из четырёх входов по индексу. Пустой вход даёт пустую сцену.");
            case GEO_COPY -> tr("Duplicates a scene with a translation, rotation, and scale step per instance.",
                    "Копирует сцену с пошаговым смещением, поворотом и масштабированием.");
            case GEO_MIRROR -> tr("Reflects geometry across an axis-aligned plane and optionally keeps the original.",
                    "Отражает геометрию относительно плоскости и при необходимости оставляет оригинал.");
            case GEO_ALIGN -> tr("Moves the bounds of a scene to the origin independently along each axis.",
                    "Привязывает минимум, центр или максимум границ сцены к нулю отдельно по каждой оси.");
            case GEO_SUBDIVIDE -> tr("Splits each triangle into four per level without smoothing the surface.",
                    "Делит каждый треугольник на четыре за уровень и сохраняет форму поверхности.");
            case GEO_WELD -> tr("Joins nearby vertices within each mesh and removes degenerate triangles.",
                    "Объединяет близкие вершины внутри каждой модели и убирает вырожденные треугольники.");
            case GEO_FLAT_NORMALS -> tr("Sets one normal per triangle for faceted lighting.",
                    "Задаёт одну нормаль на треугольник для гранёного освещения.");
            case GEO_REVERSE -> tr("Reverses triangle winding and flips the normals.",
                    "Меняет порядок обхода треугольников и разворачивает нормали.");
            case GEO_TRIANGLE_FILTER -> tr("Keeps a configurable fraction of triangles using a repeatable seed.",
                    "Оставляет заданную долю треугольников. Одно и то же зерно повторяет выбор.");
            case GEO_TWIST -> tr("Twists the mesh around an axis across its length.",
                    "Скручивает модель вокруг выбранной оси по всей её длине.");
            case GEO_BEND -> tr("Bends the mesh along an arc with a configurable axis and angle.",
                    "Изгибает модель по дуге с выбранной осью и углом.");
            case GEO_TAPER -> tr("Varies the cross-section scale between the two ends of the mesh.",
                    "Меняет масштаб поперечного сечения от одного конца модели к другому.");
            case GEO_SHEAR -> tr("Skews the mesh by mixing each coordinate with the other axes.",
                    "Скашивает модель, смещая координаты пропорционально значениям на других осях.");
            case GEO_SPHERIZE -> tr("Moves vertices toward a sphere around the center of the scene.",
                    "Смещает вершины к сфере вокруг центра сцены.");
            case GEO_GRID -> tr("Creates a subdivided plane in XZ, ready for deformation.",
                    "Создаёт плоскость XZ с ячейками, удобную для деформаций.");
            case GEO_DISK -> tr("Creates a filled disk or an annulus in XZ.",
                    "Создаёт заполненный диск или кольцо в плоскости XZ.");
            case GEO_CONE -> tr("Creates an upright cone with an optional base cap.",
                    "Создаёт конус вдоль оси Y с настраиваемым основанием.");
            case GEO_CAPSULE -> tr("Creates a cylinder with two hemispherical ends.",
                    "Создаёт цилиндр с двумя полусферическими концами.");
            case GEO_ICOSPHERE -> tr("Builds a sphere from an icosahedron with a configurable subdivision level.",
                    "Строит сферу из икосаэдра с настраиваемым числом подразделений.");
            case GEO_SUPERELLIPSOID -> tr("Generates a rounded box, ellipsoid, or diamond-like mesh by changing two exponents.",
                    "Делает скруглённый бокс, эллипсоид или ромбовидную модель с помощью двух степеней.");
            case GEO_RENDER -> tr("Renders a GEO scene to a TOP texture with camera, lighting, and background controls.",
                    "Рисует сцену GEO в текстуру TOP. Можно настроить камеру, свет и фон.");
            case MATH_CONSTANT -> tr("Outputs fixed values on up to six numeric channels for use in expressions.",
                    "Выдаёт постоянные числа в шести каналах для использования в формулах.");
            case MATH_NULL -> tr("Passes numeric channels through and supplies a fallback value when disconnected.",
                    "Передаёт числовые каналы дальше и даёт запасное значение при отсутствии входа.");
            case MATH_OP -> tr("Combines or transforms numeric channels with operations such as addition and multiplication.",
                    "Обрабатывает числовые каналы операциями сложения, умножения и другими.");
            case LFO -> tr("Generates a repeating control waveform to animate parameters over time.",
                    "Генерирует повторяющийся сигнал для анимации параметров во времени.");
            case MATH_RANGE -> tr("Maps numeric values from one configurable range into another.",
                    "Переводит числовые значения из одного настраиваемого диапазона в другой.");
            case MATH_CLAMP -> tr("Limits each numeric channel to an adjustable minimum and maximum.",
                    "Ограничивает каждый числовой канал заданными минимумом и максимумом.");
            case MATH_QUANTIZE -> tr("Snaps numeric values to multiples of a chosen step, with rounding options.",
                    "Округляет числа по заданному шагу. Можно выбрать направление округления.");
            case MATH_LOGIC -> tr("Converts numbers into on and off signals, then combines them with Boolean operations.",
                    "Преобразует числа в сигналы «вкл.» и «выкл.» и сочетает их логическими операциями.");
            case MATH_COMPARE -> tr("Compares two numeric signals and outputs a result for each channel.",
                    "Сравнивает два числовых сигнала и выдаёт результат для каждого канала.");
            case MATH_TRIG -> tr("Applies a trigonometric function to each numeric channel.",
                    "Применяет тригонометрическую функцию к каждому числовому каналу.");
            case MATH_MIX -> tr("Blends two numeric signals, optionally using a third signal to control the mix.",
                    "Смешивает два числовых сигнала. Третий вход может управлять долей смешивания.");
            case MATH_RANDOM -> tr("Generates a seeded random signal that repeats at the same project time.",
                    "Генерирует случайный сигнал с заданным seed. На том же времени проекта значения повторяются.");
            case MATH_PYTHON -> tr("Run process(ctx) on three inputs and return up to six channels. Bake once to play back without running code.",
                    "Функция process(ctx) обрабатывает три входа и возвращает до шести каналов. «Запечь» сохраняет значения для просмотра без запуска кода.");
            case MATH_TABLE -> tr("Import CSV or JSON. The selected column and next five feed chan1 to chan6. Connect a number to select the row.",
                    "Импорт CSV или JSON. Выбранный и пять следующих столбцов задают chan1–chan6. Число на входе задаёт строку.");
            case TOP_TABLE -> tr("Draw a table as text, numbers or a chart. Connect a Table node to share its data and clock.",
                    "Показывает таблицу как текст, числа или график. Подключи Table, чтобы взять её данные и время.");
            case GEO_GLB -> tr("Import a binary glTF 2.0 model with embedded materials and textures. Pick a named object and bind rotation to audio.",
               "Импорт glTF 2.0 с материалами и текстурами. Выбери объект по имени и привяжи поворот к звуку.");
            case GEO_FIELD -> tr("Move, scale, rotate and tint nearby meshes. Connect a moving sphere to the second input or animate the center directly.",
               "Сдвиг, масштаб, вращение и окраска ближних объектов. Подключи сферу ко второму входу или задай центр вручную.");
            case AUDIO_BAND -> tr("Separate a frequency band from Audio File In or Audio In. chan1 follows energy with its own attack and release.",
                 "Подключи Audio File In или Audio In. chan1 следует за энергией в полосе с отдельной атакой и спадом.");
            case MATH_GYRO -> tr("Drive 3D or effect parameters with pitch, roll and yaw in degrees. wx, wy, wz are angular rates.",
                "Управляй камерой и эффектами через pitch, roll и yaw в градусах. wx, wy, wz — угловые скорости.");
            case MATH_PAD -> tr("Map X and Y to several nodes, record your gestures and edit each axis in Animation.",
                "Свяжи X и Y с несколькими нодами. Запиши движение и поправь оси в Animation.");
            case MATH_ANIMATION -> tr("Draw keyframes to animate a parameter via chan1. Drag diamonds to change timing and value. An optional MATH or AUDIO input controls the curve position.",
                    "Задаёт анимацию параметра через chan1. Перетаскивай ромбы, чтобы менять время и значение. Вместо таймлайна позицией может управлять вход MATH или AUDIO.");
            case MATH_BEAT -> tr("Tap a tempo or enter BPM. Use beats as the clock for Step Sequencer, phase for a ramp, pulse for a switch or accent for a fading flash.",
                    "Настучи темп или введи BPM. Канал beats задаёт время секвенсору, phase даёт плавный отсчёт, pulse переключает режимы, а accent создаёт затухающую вспышку.");
            case MATH_SEQUENCER -> tr("Play up to 16 editable steps. Tap a pad to toggle it or hold it for a precise value. A Beat input overrides local tempo.",
                    "Воспроизводит до 16 шагов. Касание включает или выключает шаг, удержание открывает точное значение. Вход Beat заменяет локальный темп.");
            case TOP_MONTAGE -> tr("Cut together up to six TOP sources. Connect A–F, open Edit montage and add clips. Trim, reverse or blend them. Keep sound on the separate AUDIO route.",
                    "Собирает ролик из шести входов TOP. Подключи A–F и открой «Править монтаж». Добавляй фрагменты, меняй скорость и переходы. Звук идёт отдельно через AUDIO.");
            case TOP_PARTICLES -> tr("Emit dots with curved trails on transparent pixels. Use the optional numeric input to drive their brightness and size. Set time scale to zero to animate phase manually.",
                    "Рисует частицы с изогнутыми следами на прозрачном фоне. Числовой вход управляет яркостью и размером. При нулевой скорости времени управляй фазой вручную.");
            case MATH_TIMELINE -> tr("Supplies the current render time and frame as channels for parameter bindings.",
                    "Передаёт время и номер текущего кадра в виде каналов для привязок параметров.");
            case AUDIO_IN -> tr("Reads microphone levels and frequency bands after permission is granted.",
                    "После получения разрешения считывает уровень и полосы частот сигнала с микрофона.");
            case AUDIO_FILE -> tr("Reads audio from a file or video track for playback and analysis.",
                    "Читает звук из аудиофайла или видеодорожки для воспроизведения и анализа.");
            case AUDIO_ANALYZE -> tr("Exposes audio level, peaks, or frequency bands as control values with optional smoothing.",
                    "Выдаёт уровень, пики или полосы частот звука как управляющие значения с настраиваемым сглаживанием.");
            case AUDIO_OUT -> tr("Plays the connected file-based audio route with volume and mute controls.",
                    "Воспроизводит подключённый звук из файла с настройками громкости и отключения звука.");
            case AUDIO_NULL -> tr("Passes audio analysis channels through as a named point in the graph.",
                    "Передаёт каналы анализа звука дальше и служит именованной точкой в графе.");
            case AUDIO_COUNT -> tr("Counts signal crossings of a threshold, with adjustable steps and reset.",
                    "Считает пересечения порога сигналом с настраиваемым шагом и сбросом.");
            case AUDIO_LFO -> tr("Produces a slow repeating numeric signal with adjustable frequency and phase for audio-driven graphs.",
                    "Создаёт медленный повторяющийся числовой сигнал с настраиваемыми частотой и фазой для графов обработки звука.");
            case PLUGIN -> tr("Runs a GLSL plugin with inputs and controls defined in its manifest.",
                    "Выполняет GLSL-плагин со входами и настройками из его манифеста.");
            case SCREEN_IN -> tr("Supplies screen frames after you approve capture in Android.",
                    "Передаёт кадры экрана после подтверждения захвата в Android.");
            case SCREEN_OUT -> tr("Shows the graph result over other apps with adjustable opacity.",
                    "Показывает результат графа поверх других приложений с настраиваемой прозрачностью.");
        };
    }
}
