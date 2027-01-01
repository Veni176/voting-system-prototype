package votingsystem.setup;

import java.util.List;

/**
 * The type of an election. It fixes which areas the election can run in and
 * which contests each area gets, so an admin only picks the type and the
 * areas and the contests follow.
 */
public enum ElectionKind {

    LOCAL("Местни избори", "MUNICIPALITY", List.of("MAYOR", "COUNCIL")),
    MAYOR("Избори за кмет", "MUNICIPALITY", List.of("MAYOR")),
    COUNCIL("Избори за общински съвет", "MUNICIPALITY", List.of("COUNCIL")),
    PARLIAMENT("Избори за Народно събрание", "REGION", List.of("PARLIAMENT")),
    PRESIDENT("Избори за президент и вицепрезидент", "COUNTRY", List.of("PRESIDENT")),
    EUROPEAN("Избори за членове на Европейския парламент", "COUNTRY", List.of("EUROPEAN"));

    /** Default title for a new election of this type. */
    public final String title;
    /** The district kind its contests are in: MUNICIPALITY, REGION or COUNTRY. */
    public final String areaKind;
    /** The contests each area gets. */
    public final List<String> contestKinds;

    ElectionKind(String title, String areaKind, List<String> contestKinds) {
        this.title = title;
        this.areaKind = areaKind;
        this.contestKinds = contestKinds;
    }

    /** The name a contest of {@code contestKind} in {@code area} gets, e.g. "Кмет на община Пловдив". */
    public static String contestName(String contestKind, District area) {
        String n = area.getName();
        return switch (contestKind) {
            // "Община Пловдив" -> "Кмет на община Пловдив"; "Столична община" stays as it is.
            case "MAYOR" -> "Кмет на " + (n.startsWith("Община ") ? "община " + n.substring(7) : n);
            case "COUNCIL" -> "Общински съвет — " + n;
            case "PARLIAMENT" -> "Народно събрание — " + n;
            case "PRESIDENT" -> "Президент и вицепрезидент на републиката";
            case "EUROPEAN" -> "Членове на Европейския парламент от България";
            default -> contestKind + " — " + n;
        };
    }
}
