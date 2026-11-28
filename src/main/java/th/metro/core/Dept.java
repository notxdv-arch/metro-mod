package th.metro.core;

/** The nine departments of the Metropolitan Administration. */
public enum Dept {
    PUBLIC_WORKS("Public Works", "กรมโยธาธิการ"),
    TREASURY("Treasury", "กรมการคลัง"),
    CIVIL_AFFAIRS("Civil Affairs", "กรมพลเรือน"),
    AGRICULTURE("Agriculture", "กรมเกษตร"),
    FOREIGN_AFFAIRS("Foreign Affairs", "กรมการต่างประเทศ"),
    SECURITY("Security", "กรมความมั่นคง"),
    COMMERCE("Commerce", "กรมพาณิชย์"),
    RESOURCES_ENVIRONMENT("Resources & Environment", "กรมทรัพยากรและสิ่งแวดล้อม"),
    JUSTICE("Justice", "กรมการยุติธรรม");

    public final String en;
    public final String th;

    Dept(String en, String th) {
        this.en = en;
        this.th = th;
    }
}
