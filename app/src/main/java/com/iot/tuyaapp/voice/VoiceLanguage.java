package com.iot.tuyaapp.voice;

import java.util.Locale;

/** Languages the app understands. The recognizer knows more; a new one needs a list in {@link VoiceWords}. */
public enum VoiceLanguage {
    EN("en", "English", "Turn on the light in the living room", "Set the lamp to 50%", "Open the curtain",
            "Set the air conditioner to 22 degrees", "Turn off everything"),
    ZH("zh", "中文", "打开客厅的灯", "把灯调到50%", "打开窗帘", "空调调到22度", "关闭所有设备"),
    ES("es", "Español", "Enciende la luz del salón", "Pon la lámpara al 50%", "Abre la cortina",
            "Pon el aire acondicionado a 22 grados", "Apaga todo"),
    RU("ru", "Русский", "Включи свет в гостиной", "Яркость лампы 50%", "Открой штору",
            "Включи кондиционер на 22 градуса", "Выключи всё"),
    JA("ja", "日本語", "リビングの電気をつけて", "照明を50%にして", "カーテンを開けて", "エアコンを22度にして", "全部消して"),
    KO("ko", "한국어", "거실 불 켜 줘", "조명을 50%로 해 줘", "커튼 열어 줘", "에어컨 22도로 맞춰 줘", "모두 꺼 줘");

    public final String code;
    public final String label;
    public final String[] examples;

    VoiceLanguage(String code, String label, String... examples) {
        this.code = code;
        this.label = label;
        this.examples = examples;
    }

    /** The language with this code, else that of the phone, else English. */
    public static VoiceLanguage of(String code) {
        for (VoiceLanguage l : values()) if (l.code.equals(code)) return l;
        for (VoiceLanguage l : values()) if (l.code.equals(Locale.getDefault().getLanguage())) return l;
        return EN;
    }
}
