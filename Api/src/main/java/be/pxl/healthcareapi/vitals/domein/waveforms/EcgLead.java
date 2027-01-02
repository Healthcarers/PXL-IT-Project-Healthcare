package be.pxl.healthcareapi.vitals.domein.waveforms;

public enum EcgLead {
    I("I"),
    II("II"),
    III("III"),
    AVR("aVR"),
    AVL("aVL"),
    AVF("aVF"),
    V1("V1"),
    V2("V2"),
    V3("V3"),
    V4("V4"),
    V5("V5"),
    V6("V6");

    private final String code;

    EcgLead(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
