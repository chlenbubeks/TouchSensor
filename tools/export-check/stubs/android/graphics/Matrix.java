package android.graphics;
public class Matrix {
    private float scaleX = 1, scaleY = 1, translateX, translateY;
    public void setScale(float x, float y) { scaleX = x; scaleY = y; translateX = 0; translateY = 0; }
    public boolean postTranslate(float x, float y) { translateX += x; translateY += y; return true; }
    public boolean postScale(float x, float y) {
        scaleX *= x; translateX *= x; scaleY *= y; translateY *= y; return true;
    }
    public boolean postScale(float x,float y,float px,float py) {
        postTranslate(-px,-py);
        postScale(x,y);
        return postTranslate(px,py);
    }
    public boolean postRotate(float deg,float x,float y) {
        if (deg != 0) throw new UnsupportedOperationException();
        return true;
    }
    public boolean postConcat(Matrix after) {
        postScale(after.scaleX, after.scaleY);
        return postTranslate(after.translateX, after.translateY);
    }
    public boolean invert(Matrix out) {
        if (scaleX == 0 || scaleY == 0) return false;
        out.setScale(1f/scaleX, 1f/scaleY);
        return out.postTranslate(-translateX/scaleX,-translateY/scaleY);
    }
    public void getValues(float[] values) {
        float[] result = {scaleX,0,translateX,0,scaleY,translateY,0,0,1};
        System.arraycopy(result,0,values,0,9);
    }
    public boolean isIdentity() { return scaleX == 1 && scaleY == 1 && translateX == 0 && translateY == 0; }
    public void mapPoints(float[] xy) {
        for (int i = 0; i < xy.length; i += 2) {
            xy[i] = xy[i] * scaleX + translateX;
            xy[i + 1] = xy[i + 1] * scaleY + translateY;
        }
    }
}
