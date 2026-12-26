package ink.suibi.domain;
import java.util.UUID;

/** UTF-16 position of an object replacement character in an editable document. */
public final class Figure {
    public static final char OBJECT = '\ufffc';
    public final int offset;
    public final UUID image;

    public Figure(int offset, UUID image) { this.offset=offset; this.image=image; }
    @Override public boolean equals(Object other) {
        if (!(other instanceof Figure)) return false;
        Figure f = (Figure)other;
        return offset==f.offset && image.equals(f.image);
    }
    @Override public int hashCode() {return 31*offset + image.hashCode();}
}
