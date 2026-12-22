package com.kaiserdev.geminitrigger;

/** Logical cells inside the widget. Host placement is controlled by the launcher. */
enum HomeGrid {
    STANDARD(4,6,""), WIDE(5,9,"_5x9");

    final int columns, rows, count, dockStart;
    final String suffix;
    HomeGrid(int columns,int rows,String suffix) {
        this.columns=columns;
        this.rows=rows;
        this.count=rows*columns;
        this.dockStart=count-columns;
        this.suffix=suffix;
    }

    int firstSlot(boolean cards,boolean dock) {
        return dock ? dockStart : cards ? 2*columns : 0;
    }

    String size(boolean dock) { return columns+" × "+(dock?1:rows); }
    String config(boolean dock) { return (dock?"lumi_panel":"lumi_page")+suffix; }
    String draft() { return "lumi_draft"+suffix; }

    // Keep an incomplete row at the end instead of gaps where a suggested app is absent.
    // Never move the dock, a user selection, or a cell already saved in a pinned widget.
    <T> void alignDefaults(T[] slots,boolean cards,java.util.function.IntPredicate reserved) {
        if(this!=WIDE) return;
        int next=firstSlot(cards,false);
        for(int i=next;i<dockStart;i++) {
            if(slots[i]==null || reserved.test(i)) continue;
            while(next<i && reserved.test(next)) next++;
            if(next<i) {
                slots[next]=slots[i];
                slots[i]=null;
            }
            next++;
        }
    }

    static HomeGrid preferred(String saved,boolean origin,String device,String model,String layout) {
        if (WIDE.name().equals(saved)) return WIDE;
        if (STANDARD.name().equals(saved)) return STANDARD;
        // Only this OriginOS family has been checked against the selected grid in the launcher.
        boolean known="PD2547".equalsIgnoreCase(device) || "V2547A".equalsIgnoreCase(model);
        return origin && known && ("4".equals(layout) || layout==null) ? WIDE : STANDARD;
    }
}
