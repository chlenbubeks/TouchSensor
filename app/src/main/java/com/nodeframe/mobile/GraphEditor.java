package com.nodeframe.mobile;

import static com.nodeframe.mobile.AppLanguage.tr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class GraphEditor extends View {
    public interface Listener {
        void onSelectionChanged(String nodeId);

        void onGraphChanged();

        default void onConnectionRejected(String reason) {
        }

        default void onWireTapped(String source,String target,int port) {}

        default void onNodeTapped(String nodeId) {
        }
    }

    public interface PreviewProvider {
        NodePreviews.Frame getPreview(String nodeId);

        default void setVisibleNodes(Set<String> nodeIds) {
        }
    }

    public static final float NODE_WIDTH = 184f;
    public static final float NODE_HEIGHT = 114f;

    private static final float PORT_Y = 51.5f;
    private static final float MAX_INPUT_SPACING = 32f;
    private static final float INPUT_SPAN = 76f;
    private static final float PREVIEW_INSET = 3f;
    private static final float LABEL_HEIGHT = 16f;
    private static final float CORNER = 10f;
    private static final float PREVIEW_CORNER = 7f;
    private static final float MIN_ZOOM = .36f;
    private static final float MAX_ZOOM = 2f;
    private static final Palette DARK = new Palette(
            0xFF0B0E14, 0xFF252F3B, 0xFF3C4B5D, 0xFF43536B, 0xFF080B10,
            0xFFF4F6FB, 0xFFAAB7CC, 0xFF7CEAC5,
            0xFF1C293E, 0xFF14332F, 0xFF2B243F, 0xFF39291E, 0xFFFFA7AC);
    private static final Palette LIGHT = new Palette(
            0xFFF0F3F8, 0xFFC6D2D5, 0xFFA6B8BF, 0xFF82949C, 0xFFF9FCFC,
            0xFF161F24, 0xFF506169, 0xFF006951,
            0xFFE0EDFC, 0xFFDCF3EC, 0xFFF0E9FF, 0xFFFAE8CD, 0xFF9E2927);

    private enum Gesture { NONE, PAN, NODE, PORT, PINCH }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final Path gridDots = new Path();
    private final Path majorGridDots = new Path();
    private final Path previewClip = new Path();
    private final Set<String> linkedOutputs = new HashSet<>();
    private final Set<String> visibleNodes = new HashSet<>();
    private final ScaleGestureDetector scaleDetector;
    private final float density;
    private final int touchSlop;

    private GraphDocument document;
    private Palette palette = DARK;
    private boolean showGrid = true;
    private PreviewProvider previewProvider;
    private String selectedNodeId;
    private String armedOutputId;
    private Port hoverInput;
    private boolean hoverInputRejected;
    private GraphDocument.Node pressedNode;
    private Port pressedPort;
    private Gesture gesture = Gesture.NONE;
    private boolean moved;
    private boolean nodePositionChanged;
    private boolean awaitNextGesture;
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private float dragStartX;
    private float dragStartY;
    private float lastFocusX;
    private float lastFocusY;
    private float zoom = 1f;
    private float translationX;
    private float translationY;
    private float gridStep;
    private int gridWidth;
    private int gridHeight;

    public GraphEditor(Context context, GraphDocument document, Listener listener) {
        super(context);
        this.document = document;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScaleBegin(ScaleGestureDetector detector) {
                        lastFocusX = detector.getFocusX();
                        lastFocusY = detector.getFocusY();
                        return true;
                    }

                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float focusX = detector.getFocusX();
                        float focusY = detector.getFocusY();
                        float focusWorldX = worldX(lastFocusX);
                        float focusWorldY = worldY(lastFocusY);
                        zoom = Math.max(Math.min(MIN_ZOOM, zoom), Math.min(MAX_ZOOM,
                                zoom * detector.getScaleFactor()));
                        translationX = focusX - focusWorldX * pixelsPerUnit();
                        translationY = focusY - focusWorldY * pixelsPerUnit();
                        lastFocusX = focusX;
                        lastFocusY = focusY;
                        invalidate();
                        return true;
                    }
                });
        scaleDetector.setQuickScaleEnabled(false);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(tr("Node editor canvas", "Поле редактора нод"));
    }

    public void setAppearance(boolean light, boolean showGrid) {
        palette = light ? LIGHT : DARK;
        this.showGrid = showGrid;
        invalidate();
    }

    private float interfaceScale = 1;
    private String firstInspector;
    private String secondInspector;

    public void setInterfaceScale(float multiplier) {
        float scale = Float.isFinite(multiplier) ? Math.max(.5f, Math.min(2f, multiplier)) : 1;
        if (scale == interfaceScale) return;
        float centerX = centerWorldX();
        float centerY = centerWorldY();
        interfaceScale = scale;
        translationX = getWidth() / 2f - centerX * pixelsPerUnit();
        translationY = getHeight() / 2f - centerY * pixelsPerUnit();
        invalidate();
    }

    public void setInspectedNodes(String firstId, String secondId) {
        firstInspector = firstId;
        secondInspector = secondId;
        invalidate();
    }

    public void setPreviewProvider(PreviewProvider provider) {
        previewProvider = provider;
        invalidate();
    }

    public void setDocument(GraphDocument document) {
        setDocument(document, true);
    }

    public void setDocument(GraphDocument document, boolean fit) {
        Objects.requireNonNull(document);
        if (this.document == document) {
            return;
        }
        if (nodePositionChanged && pressedNode != null) {
            pressedNode.x = dragStartX;
            pressedNode.y = dragStartY;
        }
        awaitNextGesture |= gesture != Gesture.NONE;
        nodePositionChanged = false;
        armedOutputId = null;
        clearGesture();
        this.document = document;
        updateSelection(null);
        if (fit) fitGraph();
        else invalidate();
    }

    public void selectNode(String nodeId) {
        armedOutputId = null;
        hoverInput = null;
        updateSelection(document.find(nodeId) == null ? null : nodeId);
    }

    public String getSelectedNodeId() {
        return selectedNodeId;
    }

    public float centerWorldX() {
        return worldX(getWidth() / 2f);
    }

    public float centerWorldY() {
        return worldY(getHeight() / 2f);
    }

    float[] savedViewport() {
        return new float[]{zoom, centerWorldX(), centerWorldY()};
    }

    void restoreViewport(float[] viewport) {
        if (viewport.length != 3 || !(viewport[0] > 0f) || !Float.isFinite(viewport[0])
                || !Float.isFinite(viewport[1]) || !Float.isFinite(viewport[2])) return;
        zoom = viewport[0];
        translationX = getWidth() / 2f - viewport[1] * pixelsPerUnit();
        translationY = getHeight() / 2f - viewport[2] * pixelsPerUnit();
        invalidate();
    }

    public void revealNode(GraphDocument.Node node, int leftReserve, int topReserve,
                           int rightReserve, int bottomReserve) {
        float units = pixelsPerUnit();
        float margin = 12f * density;
        float left = leftReserve + margin;
        float right = Math.max(left, getWidth() - rightReserve - margin);
        float top = topReserve + margin;
        float bottom = Math.max(top, getHeight() - bottomReserve - margin);
        translationX += revealOffset(node.x * units + translationX, NODE_WIDTH * units, left, right);
        translationY += revealOffset(node.y * units + translationY, NODE_HEIGHT * units, top, bottom);
        invalidate();
    }

    private static float revealOffset(float start, float length, float min, float max) {
        if (length > max - min) return (min + max - length) / 2 - start;
        return Math.max(min, Math.min(start, max - length)) - start;
    }

    public void refresh() {
        if (armedOutputId != null && document.find(armedOutputId) == null) {
            armedOutputId = null;
        }
        if (hoverInput != null && document.find(hoverInput.node.id) == null) {
            hoverInput = null;
        }
        if (hoverInput != null && pressedPort != null) {
            hoverInputRejected = document.connectionError(pressedPort.node.id, hoverInput.node.id, hoverInput.index) != null;
        }
        if (selectedNodeId != null && document.find(selectedNodeId) == null) {
            updateSelection(null);
        }
        invalidate();
    }

    public void fitGraph() {
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        List<GraphDocument.Node> nodes = document.nodes();
        if (nodes.isEmpty()) {
            zoom = 1f;
            translationX = getWidth() / 2f;
            translationY = getHeight() / 2f;
        } else {
            float left = Float.POSITIVE_INFINITY;
            float top = Float.POSITIVE_INFINITY;
            float right = Float.NEGATIVE_INFINITY;
            float bottom = Float.NEGATIVE_INFINITY;
            for (GraphDocument.Node node : nodes) {
                left = Math.min(left, node.x);
                top = Math.min(top, node.y);
                right = Math.max(right, node.x + NODE_WIDTH);
                bottom = Math.max(bottom, node.y + NODE_HEIGHT);
            }
            float marginX = Math.min(24f * density, getWidth() * .12f);
            float marginY = Math.min(24f * density, getHeight() * .12f);
            double widthZoom = (getWidth() - marginX * 2f) / (((double) right - left) * density * interfaceScale);
            double heightZoom = (getHeight() - marginY * 2f) / (((double) bottom - top) * density * interfaceScale);
            zoom = (float) Math.max(.0001f, Math.min(1f, Math.min(widthZoom, heightZoom)));
            translationX = (float) ((getWidth() - ((double) left + right) * pixelsPerUnit()) / 2);
            translationY = (float) ((getHeight() - ((double) top + bottom) * pixelsPerUnit()) / 2);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (oldWidth == 0 || oldHeight == 0) {
            fitGraph();
        } else {
            translationX += (width - oldWidth) / 2f;
            translationY += (height - oldHeight) / 2f;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(palette.background);
        if (showGrid) {
            drawGrid(canvas);
        }
        canvas.save();
        canvas.translate(translationX, translationY);
        canvas.scale(pixelsPerUnit(), pixelsPerUnit());

        List<GraphDocument.Node> nodes = document.nodes();
        linkedOutputs.clear();
        for (GraphDocument.Node target : nodes) {
            for (int input = 0; input < target.inputCount(); input++) {
                GraphDocument.Node source = document.find(target.input(input));
                if (source != null) {
                    linkedOutputs.add(source.id);
                    boolean selected = target.id.equals(selectedNodeId)
                            || source.id.equals(selectedNodeId);
                    drawLink(canvas, source.x + NODE_WIDTH, source.y + PORT_Y,
                            target.x, inputPortY(target, input),
                            palette.wireColor(target.inputCategory(input), selected), selected);
                }
            }
        }
        if (gesture == Gesture.PORT && moved && pressedPort != null && pressedPort.isOutput()) {
            GraphDocument.Node source = pressedPort.node;
            float endX = hoverInput == null ? worldX(lastX) : hoverInput.node.x;
            float endY = hoverInput == null ? worldY(lastY) : inputPortY(hoverInput.node, hoverInput.index);
            drawLink(canvas, source.x + NODE_WIDTH, source.y + PORT_Y,
                    endX, endY, hoverInput != null && hoverInputRejected ? palette.rejectedWire
                            : palette.wireColor(source.type.category(), true), true);
        }
        GraphDocument.Node selected = null;
        visibleNodes.clear();
        for (GraphDocument.Node node : nodes) {
            if (node.id.equals(selectedNodeId)) {
                selected = node;
            } else {
                drawNode(canvas, node, false);
            }
        }
        if (selected != null) {
            drawNode(canvas, selected, true);
        }
        if (previewProvider != null) previewProvider.setVisibleNodes(visibleNodes);
        canvas.restore();
    }

    private void drawGrid(Canvas canvas) {
        float step = 24f * pixelsPerUnit();
        if (!(step > 0f) || !Float.isFinite(step)) return;
        while (step < density * 13f) step *= 2f;
        float period = step * 4f;
        if (!Float.isFinite(period)) return;
        float firstX = translationX % period;
        float firstY = translationY % period;
        if (firstX > 0f) firstX -= period;
        if (firstY > 0f) firstY -= period;
        if (gridStep != step || gridWidth != getWidth() || gridHeight != getHeight()) {
            updateGrid(step, period);
        }
        int save = canvas.save();
        canvas.translate(firstX, firstY);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(palette.grid);
        canvas.drawPath(gridDots, paint);
        paint.setColor(palette.majorGrid);
        canvas.drawPath(majorGridDots, paint);
        canvas.restoreToCount(save);
    }

    private void updateGrid(float step, float period) {
        gridStep = step;
        gridWidth = getWidth();
        gridHeight = getHeight();
        gridDots.rewind();
        majorGridDots.rewind();
        int column = 0;
        for (float x = 0f; x <= gridWidth + period; x += step, column++) {
            int row = 0;
            for (float y = 0f; y <= gridHeight + period; y += step, row++) {
                boolean major = column % 4 == 0 && row % 4 == 0;
                Path dots = major ? majorGridDots : gridDots;
                dots.addCircle(x, y, density * (major ? 1.35f : .8f), Path.Direction.CW);
            }
        }
    }

    private void drawNode(Canvas canvas, GraphDocument.Node node, boolean selected) {
        float x = node.x;
        float y = node.y;
        float right = x + NODE_WIDTH;
        float bottom = y + NODE_HEIGHT;
        if (right + 12f < worldX(0f) || x - 12f > worldX(getWidth())
                || bottom + 12f < worldY(0f) || y - 12f > worldY(getHeight())) {
            return;
        }
        if (previewProvider != null) visibleNodes.add(node.id);
        GraphDocument.Category category = node.type.category();
        boolean inspected = node.id.equals(firstInspector) || node.id.equals(secondInspector);
        float labelTop = bottom - LABEL_HEIGHT;
        paint.setColor(withAlpha(0, selected ? 42 : 22));
        rect.set(x, y + 2f, right, bottom + 2f);
        canvas.drawRoundRect(rect, CORNER, CORNER, paint);
        paint.setColor(palette.nodeSurface(category));
        rect.set(x, y, right, bottom);
        canvas.drawRoundRect(rect, CORNER, CORNER, paint);

        rect.set(x + PREVIEW_INSET, y + PREVIEW_INSET, right - PREVIEW_INSET, labelTop);
        paint.setColor(palette.screen);
        canvas.drawRoundRect(rect, PREVIEW_CORNER, PREVIEW_CORNER, paint);
        NodePreviews.Frame frame = previewProvider == null ? null : previewProvider.getPreview(node.id);
        if (frame != null) {
            int save = canvas.save();
            previewClip.rewind();
            previewClip.addRoundRect(rect, PREVIEW_CORNER, PREVIEW_CORNER, Path.Direction.CW);
            canvas.clipPath(previewClip);
            frame.draw(canvas, rect);
            canvas.restoreToCount(save);
        } else if (node.type.isSource() || node.type.isEffect()) {
            paint.setColor(palette.nodeSurface(category));
            canvas.drawCircle(rect.centerX(), rect.centerY(), 16f, paint);
            drawEmptyNode(canvas, node.type, rect.centerX(), rect.centerY());
        }

        rect.set(x, y, right, bottom);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(outlineWidth(selected ? 2f : inspected ? 1.55f : .85f));
        paint.setColor(selected ? palette.accent : inspected ? palette.wireColor(category,true) : palette.frame);
        canvas.drawRoundRect(rect, CORNER, CORNER, paint);
        paint.setStyle(Paint.Style.FILL);

        float labelCenter = labelTop + LABEL_HEIGHT / 2f - .5f;
        String categoryLabel = category.name();
        textPaint.setColor(palette.wireColor(category, true));
        textPaint.setTextSize(8f);
        float categoryStart = right - 10f - textPaint.measureText(categoryLabel);
        paint.setColor(withAlpha(palette.wireColor(category,true),34));
        canvas.drawRoundRect(categoryStart-4f,labelCenter-5.7f,right-6f,labelCenter+5.7f,3.8f,3.8f,paint);
        drawCenteredText(canvas, categoryLabel, categoryStart, labelCenter);
        textPaint.setColor(palette.text);
        textPaint.setTextSize(10.8f);
        CharSequence name = TextUtils.ellipsize(node.name(), textPaint, categoryStart - x - 18f,
                TextUtils.TruncateAt.END);
        drawCenteredText(canvas, name, x + 9f, labelCenter);

        int inputCount = node.inputCount();
        for (int input = 0; input < inputCount; input++) {
            float portY = inputPortY(node, input);
            boolean hovered = hoverInput != null && hoverInput.node == node && hoverInput.index == input;
            GraphDocument.Category inputCategory = node.inputCategory(input);
            int color = hovered && hoverInputRejected ? palette.rejectedWire : palette.wireColor(inputCategory, hovered);
            drawPort(canvas, x, portY, node.input(input) != null, hovered, color);
            if (node.type == GraphDocument.Type.TOP_CUBE_MAP || node.type == GraphDocument.Type.TOP_MONTAGE) {
                drawInputLabel(canvas, x, portY, inputCategory, node.inputLabel(input), hovered);
            } else if (inputCount > 1) {
                int number = node.type == GraphDocument.Type.COMPOSITE ? input + 1 : input;
                drawInputLabel(canvas, x, portY, inputCategory, Integer.toString(number), hovered);
            } else if (inputCategory != category) {
                drawInputLabel(canvas, x, portY, inputCategory, inputCategory.name(), hovered);
            }
        }
        if (node.hasOutput()) {
            boolean sourceOfDrag = gesture == Gesture.PORT && moved && pressedPort != null
                    && pressedPort.isOutput() && node.id.equals(pressedPort.node.id);
            boolean armed = node.id.equals(armedOutputId) || sourceOfDrag;
            drawPort(canvas, right, y + PORT_Y, linkedOutputs.contains(node.id), armed, palette.wireColor(category, armed));
        }
    }

    private void drawCenteredText(Canvas canvas, CharSequence content, float x, float centerY) {
        float baseline = centerY - (textPaint.ascent() + textPaint.descent()) / 2f;
        canvas.drawText(content, 0, content.length(), x, baseline, textPaint);
    }

    private void drawEmptyNode(Canvas canvas, GraphDocument.Type type, float x, float y) {
        boolean geometry = type.category() == GraphDocument.Category.GEO;
        paint.setColor(geometry ? palette.wireColor(GraphDocument.Category.GEO, true) : palette.secondaryText);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.35f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (!geometry && type.isSource()) {
            rect.set(x - 9f, y - 6.5f, x + 9f, y + 6.5f);
            canvas.drawRoundRect(rect, 1.7f, 1.7f, paint);
        }
        path.reset();
        if (geometry) {
            path.moveTo(x, y - 9f);
            path.lineTo(x + 8f, y - 4.5f);
            path.lineTo(x + 8f, y + 4.5f);
            path.lineTo(x, y + 9f);
            path.lineTo(x - 8f, y + 4.5f);
            path.lineTo(x - 8f, y - 4.5f);
            path.close();
            path.moveTo(x - 8f, y - 4.5f);
            path.lineTo(x, y);
            path.lineTo(x + 8f, y - 4.5f);
            path.moveTo(x, y);
            path.lineTo(x, y + 9f);
        } else if (type == GraphDocument.Type.VIDEO) {
            path.moveTo(x - 1.8f, y - 2.8f);
            path.lineTo(x + 3.2f, y);
            path.lineTo(x - 1.8f, y + 2.8f);
            path.close();
        } else if (type == GraphDocument.Type.IMAGE) {
            path.moveTo(x - 6.5f, y + 3.5f);
            path.lineTo(x - 2.2f, y - .9f);
            path.lineTo(x + 1f, y + 2f);
            path.lineTo(x + 3.3f, y - .2f);
            path.lineTo(x + 6.5f, y + 3.5f);
            canvas.drawCircle(x + 2.6f, y - 3f, .7f, paint);
        } else {
            path.moveTo(x - 7.5f, y - 3.2f);
            path.lineTo(x + 7.5f, y - 3.2f);
            path.moveTo(x - 7.5f, y + 3.2f);
            path.lineTo(x + 7.5f, y + 3.2f);
            path.moveTo(x - 2.4f, y - 5.7f);
            path.lineTo(x - 2.4f, y - .7f);
            path.moveTo(x + 2.4f, y + .7f);
            path.lineTo(x + 2.4f, y + 5.7f);
        }
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawLink(Canvas canvas, float x1, float y1, float x2, float y2,
                          int color, boolean emphasized) {
        float ease = WireSignal.control(x2-x1);
        path.reset();
        path.moveTo(x1, y1);
        path.cubicTo(x1 + ease, y1, x2 - ease, y2, x2, y2);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (emphasized) {
            paint.setColor(withAlpha(color, 37));
            paint.setStrokeWidth(outlineWidth(4.6f));
            canvas.drawPath(path, paint);
        }
        paint.setColor(color);
        paint.setStrokeWidth(outlineWidth(emphasized ? 1.8f : 1.45f));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawPort(Canvas canvas, float x, float y, boolean connected, boolean armed, int color) {
        float radius = Math.max(4f, Math.min(6f, 3f / zoom));
        if (armed) {
            paint.setColor(withAlpha(color, 60));
            canvas.drawCircle(x, y, radius + 3.9f, paint);
        }
        paint.setColor(palette.background);
        canvas.drawCircle(x, y, radius + .8f, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
        if (!connected && !armed) {
            paint.setColor(palette.background);
            canvas.drawCircle(x, y, radius * .57f, paint);
        }
    }

    private void drawInputLabel(Canvas canvas, float x, float y, GraphDocument.Category category,
                                String label, boolean hovered) {
        textPaint.setTextSize(8.5f);
        float left = x + 9f;
        rect.set(left - 2f, y - 6f, left + textPaint.measureText(label) + 2f, y + 6f);
        paint.setColor(palette.nodeSurface(category));
        canvas.drawRoundRect(rect, 4f, 4f, paint);
        textPaint.setColor(hovered ? palette.wireColor(category, true) : palette.text);
        drawCenteredText(canvas, label, left, y);
    }

    private static float inputPortY(GraphDocument.Node node, int index) {
        int intervals = node.inputCount() - 1;
        float spacing = Math.min(MAX_INPUT_SPACING, INPUT_SPAN / Math.max(1, intervals));
        return node.y + PORT_Y + (index - intervals / 2f) * spacing;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (awaitNextGesture) {
            if (action != MotionEvent.ACTION_DOWN) {
                return true;
            }
            awaitNextGesture = false;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            persistMovement();
            gesture = Gesture.PINCH;
            armedOutputId = null;
            hoverInput = null;
            invalidate();
        }
        scaleDetector.onTouchEvent(event);
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                beginGesture(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (gesture != Gesture.PINCH) {
                    moveGesture(event.getX(), event.getY());
                }
                return true;
            case MotionEvent.ACTION_UP:
                endGesture(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_CANCEL:
                persistMovement();
                clearGesture();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void beginGesture(float x, float y) {
        downX = lastX = x;
        downY = lastY = y;
        moved = false;
        nodePositionChanged = false;
        pressedPort = findPort(x, y, false);
        if (pressedPort != null) {
            gesture = Gesture.PORT;
            return;
        }
        pressedNode = findNode(x, y);
        if (pressedNode != null) {
            gesture = Gesture.NODE;
            dragStartX = pressedNode.x;
            dragStartY = pressedNode.y;
        } else {
            gesture = Gesture.PAN;
        }
    }

    private void moveGesture(float x, float y) {
        if (!moved && Math.hypot(x - downX, y - downY) < touchSlop) {
            return;
        }
        moved = true;
        switch (gesture) {
            case NODE:
                armedOutputId = null;
                pressedNode.x = dragStartX + (x - downX) / pixelsPerUnit();
                pressedNode.y = dragStartY + (y - downY) / pixelsPerUnit();
                nodePositionChanged = true;
                break;
            case PAN:
                translationX += x - lastX;
                translationY += y - lastY;
                break;
            case PORT:
                if (pressedPort.isOutput()) {
                    Port candidate = findPort(x, y, true);
                    if (candidate == null || hoverInput == null || candidate.node != hoverInput.node
                            || candidate.index != hoverInput.index) {
                        hoverInput = candidate;
                        hoverInputRejected = candidate != null
                                && document.connectionError(pressedPort.node.id, candidate.node.id, candidate.index) != null;
                    }
                }
                break;
            default:
                break;
        }
        lastX = x;
        lastY = y;
        invalidate();
    }

    private void endGesture(float x, float y) {
        if (gesture != Gesture.PINCH && gesture != Gesture.NONE) {
            moveGesture(x, y);
            if (!moved) {
                performClick();
            }
            switch (gesture) {
                case PORT:
                    endPortGesture(x, y);
                    break;
                case NODE:
                    armedOutputId = null;
                    String tappedId = pressedNode.id;
                    updateSelection(tappedId);
                    if (!moved) {
                        listener.onNodeTapped(tappedId);
                    }
                    break;
                case PAN:
                    if (!moved) {
                        armedOutputId = null;
                        Port wire=findLink(worldX(x),worldY(y));
                        if(wire==null)updateSelection(null);
                        else listener.onWireTapped(wire.node.input(wire.index),wire.node.id,wire.index);
                    }
                    break;
                default:
                    break;
            }
        }
        persistMovement();
        clearGesture();
    }

    private Port findLink(float x,float y){
        Port found=null;float nearest=13f/zoom;
        for(GraphDocument.Node target:document.nodes()){
            for(int i=0;i<target.inputCount();i++){
                GraphDocument.Node source=document.find(target.input(i));
                if(source==null)continue;
                float a=source.x+NODE_WIDTH,b=source.y+PORT_Y,c=target.x,d=inputPortY(target,i);
                if(y<Math.min(b,d)-nearest||y>Math.max(b,d)+nearest
                    ||x<Math.min(a,c)-112-nearest||x>Math.max(a,c)+112+nearest)continue;
                float distance=WireSignal.distance(a,b,c,d,x,y);
                if(distance<=nearest){nearest=distance;found=new Port(target,i);}
            }
        }
        return found;
    }
    private void endPortGesture(float x, float y) {
        GraphDocument.Node node = pressedPort.node;
        if (pressedPort.isOutput()) {
            if (moved) {
                Port target = findPort(x, y, true);
                armedOutputId = null;
                if (target != null) {
                    connect(node.id, target);
                }
            } else {
                armedOutputId = node.id.equals(armedOutputId) ? null : node.id;
                updateSelection(node.id);
            }
        } else if (!moved) {
            String sourceId = armedOutputId;
            if (sourceId != null) {
                if (connect(sourceId, pressedPort)) armedOutputId = null;
            } else {
                updateSelection(node.id);
            }
        }
    }

    private void clearGesture() {
        gesture = Gesture.NONE;
        hoverInput = null;
        pressedNode = null;
        pressedPort = null;
        moved = false;
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        invalidate();
    }

    private void persistMovement() {
        if (nodePositionChanged) {
            nodePositionChanged = false;
            listener.onGraphChanged();
        }
    }

    private boolean connect(String source, Port target) {
        String targetId = target.node.id;
        String reason = document.connectionError(source, targetId, target.index);
        if (reason != null) {
            RenderTrace.event("graph.connect.invalid");
            listener.onConnectionRejected(reason);
            return false;
        }
        if (document.connect(source, targetId, target.index)) {
            if(RenderTrace.recording())RenderTrace.event("graph.connect "+target.node.type.name()+" port="+target.index);
            listener.onGraphChanged();
        }
        updateSelection(targetId);
        return true;
    }

    private void updateSelection(String nodeId) {
        if (!Objects.equals(nodeId, selectedNodeId)) {
            selectedNodeId = nodeId;
            listener.onSelectionChanged(nodeId);
        }
        invalidate();
    }

    private GraphDocument.Node findNode(float x, float y) {
        float graphX = worldX(x);
        float graphY = worldY(y);
        GraphDocument.Node selected = document.find(selectedNodeId);
        if (contains(selected, graphX, graphY)) {
            return selected;
        }
        List<GraphDocument.Node> nodes = document.nodes();
        for (int i = nodes.size() - 1; i >= 0; i--) {
            GraphDocument.Node node = nodes.get(i);
            if (contains(node, graphX, graphY)) {
                return node;
            }
        }
        return null;
    }

    private Port findPort(float x, float y, boolean inputsOnly) {
        float graphX = worldX(x);
        float graphY = worldY(y);
        float radius = Math.max(11f, (inputsOnly ? 23f : 18f) / zoom);
        Port nearest = null;
        float nearestDistance = radius * radius;
        for (GraphDocument.Node node : document.nodes()) {
            float dx = graphX - node.x;
            for (int input = 0; input < node.inputCount(); input++) {
                float dy = graphY - inputPortY(node, input);
                float distance = dx * dx + dy * dy;
                if (distance < nearestDistance) {
                    nearest = new Port(node, input);
                    nearestDistance = distance;
                }
            }
            if (!inputsOnly && node.hasOutput()) {
                dx -= NODE_WIDTH;
                float dy = graphY - node.y - PORT_Y;
                float distance = dx * dx + dy * dy;
                if (distance < nearestDistance) {
                    nearest = new Port(node, Port.OUTPUT);
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private static boolean contains(GraphDocument.Node node, float x, float y) {
        return node != null && x >= node.x && y >= node.y
                && x <= node.x + NODE_WIDTH && y <= node.y + NODE_HEIGHT;
    }

    private float pixelsPerUnit() {
        return density * zoom * interfaceScale;
    }

    private float worldX(float x) {
        return (x - translationX) / pixelsPerUnit();
    }

    private float worldY(float y) {
        return (y - translationY) / pixelsPerUnit();
    }

    private float outlineWidth(float units) {
        return Math.max(units, .75f / zoom);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }

    private static final class Palette {
        final int background;
        final int grid;
        final int majorGrid;
        final int frame;
        final int screen;
        final int text;
        final int secondaryText;
        final int accent;
        final int top;
        final int math;
        final int audio;
        final int geo;
        final int rejectedWire;

        Palette(int background, int grid, int majorGrid, int frame, int screen, int text,
                int secondaryText, int accent, int top, int math, int audio, int geo,
                int rejectedWire) {
            this.background = background;
            this.grid = grid;
            this.majorGrid = majorGrid;
            this.frame = frame;
            this.screen = screen;
            this.text = text;
            this.secondaryText = secondaryText;
            this.accent = accent;
            this.top = top;
            this.math = math;
            this.audio = audio;
            this.geo = geo;
            this.rejectedWire = rejectedWire;
        }

        int nodeSurface(GraphDocument.Category category) {
            return switch (category) {
                case TOP -> top;
                case MATH -> math;
                case AUDIO -> audio;
                case GEO -> geo;
            };
        }

        int wireColor(GraphDocument.Category category, boolean emphasized) {
            int color = TouchSensorTheme.family(category, this == LIGHT);
            return emphasized ? color : withAlpha(color, 194);
        }
    }

    private static final class Port {
        static final int OUTPUT = -1;

        final GraphDocument.Node node;
        final int index;

        Port(GraphDocument.Node node, int index) {
            this.node = node;
            this.index = index;
        }

        boolean isOutput() {
            return index == OUTPUT;
        }
    }
}
