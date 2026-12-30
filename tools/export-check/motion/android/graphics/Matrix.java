package android.graphics;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;

/** Canvas and transform effects use Android's left-multiplication order for post operations. */
public class Matrix {
    final AffineTransform matrix=new AffineTransform();
    public void setScale(float x,float y){matrix.setToScale(x,y);}
    public boolean postTranslate(float x,float y){matrix.preConcatenate(AffineTransform.getTranslateInstance(x,y));return true;}
    public boolean postScale(float x,float y){matrix.preConcatenate(AffineTransform.getScaleInstance(x,y));return true;}
    public boolean postScale(float x,float y,float px,float py){
        postTranslate(-px,-py);postScale(x,y);return postTranslate(px,py);
    }
    public boolean postRotate(float degrees,float x,float y){
        matrix.preConcatenate(AffineTransform.getRotateInstance(Math.toRadians(degrees),x,y));return true;
    }
    public boolean postConcat(Matrix after){matrix.preConcatenate(after.matrix);return true;}
    public boolean invert(Matrix out){
        try{out.matrix.setTransform(matrix.createInverse());return true;}
        catch(NoninvertibleTransformException e){return false;}
    }
    public void getValues(float[] values){
        double[] m=new double[6];matrix.getMatrix(m);
        float[] v={(float)m[0],(float)m[2],(float)m[4],(float)m[1],(float)m[3],(float)m[5],0,0,1};
        System.arraycopy(v,0,values,0,9);
    }
    public boolean isIdentity(){return matrix.isIdentity();}
    public void mapPoints(float[] xy){matrix.transform(xy,0,xy,0,xy.length/2);}
}
