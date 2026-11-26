package com.pinhao.app;
import java.util.*;

/** Tests actual output geometry, not Android UI implementation details. */
public final class LayoutEngineTest {
    static int assertions=0;
    static void check(boolean value,String name){assertions++;if(!value)throw new AssertionError(name);}
    static void near(float actual,float expected,String name){check(Math.abs(actual-expected)<1.1f,name+": "+actual+" != "+expected);}
    static List<LayoutEngine.Size> sizes(int... values){
        List<LayoutEngine.Size> result=new ArrayList<>();
        for(int i=0;i<values.length;i+=2)result.add(new LayoutEngine.Size(values[i],values[i+1]));return result;
    }
    static LayoutEngine.Plan layout(List<LayoutEngine.Size> sizes,int mode,int width,int gap,int columns){
        return LayoutEngine.plan(sizes,mode,width,gap,columns,LayoutEngine.EXPORT_PIXELS,LayoutEngine.EXPORT_DIMENSION);
    }
    static void invariants(LayoutEngine.Plan p,int count){
        check(p.width>0&&p.height>0,"positive output");
        check((long)p.width*p.height<=LayoutEngine.EXPORT_PIXELS,"pixel budget");
        check(Math.max(p.width,p.height)<=LayoutEngine.EXPORT_DIMENSION,"dimension budget");
        check(p.cells.size()==count,"one cell per photo");
        for(LayoutEngine.Cell c:p.cells){
            check(c.left>=0&&c.top>=0&&c.width()>0&&c.height()>0,"valid cell");
            check(c.right<=p.width+0.1&&c.bottom<=p.height+0.1,"cell in canvas");
        }
    }
    public static void main(String[] args){
        LayoutEngine.Plan v=layout(sizes(400,200,200,400),0,1080,16,2);
        check(v.width==1080&&v.height==2716,"vertical preserves aspect ratios and gap");
        near(v.cells.get(1).top,556,"second image starts after gap");
        LayoutEngine.Plan h=layout(sizes(400,200,200,400),1,1080,10,2);
        check(h.height==428,"horizontal common height");near(h.cells.get(0).right,856,"horizontal width");
        near(h.cells.get(1).left,866,"horizontal gap");near(h.cells.get(1).right,1080,"total width");
        LayoutEngine.Plan grid=layout(sizes(400,200,200,400,600,600),2,1080,20,2);
        check(grid.height==1080,"two-row grid size");near(grid.cells.get(2).top,550,"grid wraps in order");
        check(!grid.reduced,"ordinary layout retains resolution");
        LayoutEngine.Plan single=layout(sizes(400,200),2,1080,32,3);
        near(single.cells.get(0).width(),1080,"single image no empty columns");
        ArrayList<LayoutEngine.Size> tall=new ArrayList<>();
        for(int i=0;i<30;i++)tall.add(new LayoutEngine.Size(100,10000));
        LayoutEngine.Plan limited=layout(tall,0,2048,32,2);
        check(limited.reduced,"extreme long image adapts");invariants(limited,30);
        Random r=new Random(719);
        for(int iteration=0;iteration<400;iteration++){
            int n=1+r.nextInt(30);ArrayList<LayoutEngine.Size> images=new ArrayList<>();
            for(int i=0;i<n;i++)images.add(new LayoutEngine.Size(100+r.nextInt(8000),100+r.nextInt(8000)));
            int m=r.nextInt(3);LayoutEngine.Plan p=layout(images,m,2048,8,r.nextBoolean()?2:3);invariants(p,n);
            if(m==0)for(int i=1;i<n;i++)check(p.cells.get(i).top>=p.cells.get(i-1).bottom,"vertical order");
            if(m==1)for(int i=1;i<n;i++)check(p.cells.get(i).left>=p.cells.get(i-1).right,"horizontal order");
        }
        boolean rejected=false;try{layout(sizes(20,20,20,20),1,10,32,2);}catch(IllegalArgumentException ex){rejected=true;}
        check(rejected,"impossible gaps rejected");
        System.out.println("PASS: "+assertions+" assertions, including 400 randomized layouts.");
    }
}
