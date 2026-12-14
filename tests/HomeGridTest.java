package com.kaiserdev.geminitrigger;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public final class HomeGridTest {
    private static void check(boolean ok,String name) {
        if(!ok) throw new AssertionError(name);
    }
    private static Element xml(String kind,String file) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("app/res/"+kind+"/"+file+".xml")).getDocumentElement();
    }
    public static void main(String[] args) throws Exception {
        check(HomeGrid.preferred(null,true,"PD2547","V2547A","4")==HomeGrid.WIDE,"Vivo 5 x 9");
        check(HomeGrid.preferred(null,true,"PD2547","V2547A","1")==HomeGrid.STANDARD,"other grid");
        check(HomeGrid.preferred(null,false,"PD2547","V2547A","4")==HomeGrid.STANDARD,"other OS");
        check(HomeGrid.preferred(null,true,"unknown","unknown","4")==HomeGrid.STANDARD,"unknown device");
        check(HomeGrid.preferred("STANDARD",true,"PD2547","V2547A","4")==HomeGrid.STANDARD,"manual 4 x 6");
        check(HomeGrid.preferred("WIDE",false,"","",null)==HomeGrid.WIDE,"manual 5 x 9");
        check(HomeGrid.STANDARD.draft().equals("lumi_draft"),"old draft");
        Set<String> configs=new HashSet<>();
        for(HomeGrid grid:HomeGrid.values()) {
            boolean wide=grid==HomeGrid.WIDE;
            check(configs.add(grid.draft()),"independent draft");
            check(grid.count-grid.firstSlot(true,false)==(wide?35:16),"clock mode count");
            check(grid.count-grid.firstSlot(false,false)==(wide?45:24),"icons mode count");
            Set<String> cells=new HashSet<>();
            for(boolean dock:new boolean[]{false,true}) {
                check(configs.add(grid.config(dock)),"independent saved widget");
                check(grid.count-grid.firstSlot(true,true)==grid.columns,"dock count");
                String layout=(dock?"lumi_dock":"lumi_page")+grid.suffix;
                Element def=xml("xml",layout);
                check(def.getAttribute("android:targetCellWidth").equals(""+grid.columns),"launcher columns");
                check(def.getAttribute("android:targetCellHeight").equals(""+(dock?1:grid.rows)),"launcher rows");
                check(def.getAttribute("android:initialLayout").equals("@layout/"+layout),"initial layout");
                Element views=xml("layout",layout);
                if(!dock) {
                    NodeList includes=views.getElementsByTagName("include");
                    check(includes.getLength()==2,"shared cards and dock");
                    check(((Element)includes.item(1)).getAttribute("layout").equals("@layout/lumi_dock"+grid.suffix),"matching dock");
                }
                NodeList images=views.getElementsByTagName("ImageView");
                check(images.getLength()==(dock?grid.columns:grid.dockStart),"layout capacity");
                for(int n=0;n<images.getLength();n++){
                    Element img=(Element)images.item(n);
                    String name=img.getAttribute("android:id");
                    check(cells.add(name) && name.equals("@+id/lumi_slot_"+(n+(dock?grid.dockStart:0))),"unique slot "+name);
                    check(img.getParentNode().getAttributes().getNamedItem("android:id").getNodeValue()
                            .equals("@+id/lumi_row_"+(dock?grid.rows-1:n/grid.columns)),"row width");
                }
            }
            check(cells.size()==grid.count,"visible slots");
            check(glassDefaults(wide).length==grid.count,"default app slots");
            System.out.println("PASS "+grid.size(false)+" + "+grid.size(true)+", "+cells.size()+" slots");
        }
        Set<Integer> ids=new HashSet<>();
        for(int id:GlassHome.SLOTS) ids.add(id);
        check(ids.size()==45,"distinct resource ids");
        String[] sparse=new String[45];
        sparse[11]="calendar"; sparse[12]="pinned"; sparse[18]="camera"; sparse[38]="music"; sparse[40]="phone";
        HomeGrid.WIDE.alignDefaults(sparse,true,i->i==12 || i==10);
        check(sparse[10]==null && "calendar".equals(sparse[11]) && "pinned".equals(sparse[12])
                && "camera".equals(sparse[13]) && "music".equals(sparse[14])
                && "phone".equals(sparse[40]),"compact gaps and preserve saved positions");
    }
    private static String[] glassDefaults(boolean wide) throws Exception {
        java.lang.reflect.Field field=GlassHome.class.getDeclaredField(wide?"WIDE_DEFAULTS":"DEFAULTS");
        field.setAccessible(true);
        return (String[])field.get(null);
    }
}
