package com.pinhao.app;
import java.util.*;
public final class EditorStateTest {
    static int checks;
    static void check(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
    static EditorState sample(){EditorState s=new EditorState();for(int i=0;i<6;i++)s.photos.add(new EditorState.Photo(""+i,""+i,100,200));return s;}
    static String order(EditorState s){StringBuilder b=new StringBuilder();for(EditorState.Photo p:s.photos)b.append(p.path);return b.toString();}
    public static void main(String[] args){
        EditorState s=sample();s.selected.addAll(Arrays.asList("1","3"));s.move(new HashSet<>(s.selected),6);
        check(order(s).equals("024513"),"non-adjacent group moves to end preserving order");
        check(s.selected.size()==2,"selection survives move");s.undo();check(order(s).equals("012345"),"undo restores order");
        s.redo();check(order(s).equals("024513"),"redo restores move");s.undo();
        s.move(new HashSet<>(Arrays.asList("3","5")),0);check(order(s).equals("350124"),"group moves before first");
        s.undo();s.remove(new HashSet<>(Arrays.asList("1","3")));check(order(s).equals("0245"),"batch delete");
        check(s.referencedPaths().contains("1"),"undo keeps removed files referenced");
        s.undo();check(order(s).equals("012345"),"batch delete one undo step");check(s.selected.contains("1"),"undo restores selection");
        s.checkpoint();s.width=2048;s.paper=123;s.undo();check(s.width==1080&&s.paper==-1,"undo restores options");
        s.checkpoint();s.gap=16;check(!s.canRedo(),"new edit clears redo branch");
        for(int i=0;i<25;i++){s.checkpoint();s.gap=i;}
        int undos=0;while(s.canUndo()){s.undo();undos++;}check(undos==20,"history bounded at 20");
        s=sample();s.width=0;check(s.plan().width==100,"original width plan supports persisted settings");
        System.out.println("PASS: "+checks+" editor regression checks.");
    }
}
