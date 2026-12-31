package android.graphics;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;

/** Canvas and transform effects use Android's left-multiplication order for post operations. */
public class Matrix {
    final AffineTransform matrix=new AffineTransform();
    /** Rectangle to parallelogram, the affine subset used by the benchmark fixture. */
    public boolean setPolyToPoly(float[] a,int i,float[] b,int j,int n) {
        if(n!=4 || a[i+1]!=a[i+3] || a[i]!=a[i+6] ||
                Math.abs(b[j]+b[j+4]-b[j+2]-b[j+6])>.001 ||
                Math.abs(b[j+1]+b[j+5]-b[j+3]-b[j+7])>.001) throw new AssertionError("Requires perspective");
        double dx=a[i+2]-a[i],dy=a[i+7]-a[i+1];
        if(dx==0||dy==0)return false;
        matrix.setTransform((b[j+2]-b[j])/dx,(b[j+3]-b[j+1])/dx,
                (b[j+6]-b[j])/dy,(b[j+7]-b[j+1])/dy,b[j],b[j+1]);
        matrix.translate(-a[i],-a[i+1]);
        return true;
    }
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
