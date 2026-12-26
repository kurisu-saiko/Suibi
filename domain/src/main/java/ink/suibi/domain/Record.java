package ink.suibi.domain;

import java.util.*;

/** Immutable change. Images are referenced by stable IDs, never paths or gallery URIs. */
public final class Record {
    public static final UUID GLOBAL = new UUID(0,0);
    public final UUID space,id,art;
    public final String title,body;
    public final long modified;
    public final boolean deleted;
    public final List<Figure> figures;
    public final int strength;

    public Record(UUID space, UUID id, String title,String body,long modified,boolean deleted){
        this(space,id,title,body,modified,deleted,Collections.emptyList(),null,0);
    }

    public Record(UUID space, UUID id,String title,String body,long modified,boolean deleted,
                  List<Figure> figures,UUID art,int strength){
        this.space=space;this.id=id;this.title=title;this.body=body;this.modified=modified;
        this.deleted=deleted;this.figures=Collections.unmodifiableList(new ArrayList<>(figures));
        this.art=art;this.strength=strength;
    }

    public static Record section(UUID space,String name,UUID art){
        if (GLOBAL.equals(space)) throw new IllegalArgumentException("Reserved scope");
        return new Record(space,null,name.trim(),"",System.currentTimeMillis(),false,
                Collections.emptyList(),art,0);
    }

    public static Record wallpaper(UUID art,int strength) {
        return new Record(GLOBAL,null,"","",System.currentTimeMillis(),false,
                Collections.emptyList(),art,strength);
    }

    public String excerpt() {
        String text=body.substring(0,Math.min(200,body.length())).replace(String.valueOf(Figure.OBJECT),"").trim();
        return text.isEmpty()&&!figures.isEmpty()?"图片随笔":text;
    }
}
