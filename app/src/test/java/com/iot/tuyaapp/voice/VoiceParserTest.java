package com.iot.tuyaapp.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.model.Room;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sentences as the recognizer writes them, also with its typical mistakes, and what the app makes of them. */
public class VoiceParserTest {
    private final List<Room> rooms = new ArrayList<>();
    private final List<Device> devices = new ArrayList<>();
    private VoiceParser parser;

    @Before
    public void home() {
        // Android knows the readings of all characters; here only those that the tests confuse.
        Map<String, String> readings = new HashMap<>();
        String[] pairs = {"窗chuāng", "创chuàng", "創chuàng", "帘lián", "连lián", "聯lián", "厨chú", "房fáng", "廳tīng", "厅tīng", "燈dēng", "灯dēng",
                "調tiáo", "调tiáo", "空kōng", "關guān", "关guān", "臥wò", "卧wò", "开kāi", "開kāi"};
        for (String p : pairs) readings.put(p.substring(0, 1), p.substring(1));
        parser = new VoiceParser(c -> readings.getOrDefault(c, c));

        for (String name : new String[]{"Living Room", "Kitchen", "Bedroom"}) rooms.add(new Room(name, name, 0, 0));
        add(DeviceType.LAMP, "Ceiling Light", "Living Room").brightness = 80;
        add(DeviceType.SMART_PLUG, "TV Plug", "Living Room");
        add(DeviceType.AIR_CONDITIONER, "Air Conditioner", "Living Room").hubId = "hub";
        add(DeviceType.LAMP, "Pantry Light", "Kitchen");
        add(DeviceType.FINGERBOT, "Coffee Maker", "Kitchen");
        add(DeviceType.LAMP, "Nightstand", "Bedroom");
        add(DeviceType.CURTAIN_MOTOR, "Curtain", "Bedroom");
        add(DeviceType.TEMP_SENSOR, "Bedroom Climate", "Bedroom");
    }

    private Device add(DeviceType type, String name, String room) {
        Device d = new Device();
        d.id = name;
        d.type = type;
        d.name = name;
        d.roomId = room;
        d.tuyaId = "id";
        devices.add(d);
        return d;
    }

    private VoiceCommand parse(VoiceLanguage l, String text) {
        return parser.parse(text, l, rooms, devices, null);
    }

    private void does(VoiceLanguage l, String text, String expected) {
        VoiceCommand c = parse(l, text);
        assertNull(text + ": " + c.problem, c.problem);
        assertEquals(text, expected, c.summary);
    }

    private void doesAtOnce(VoiceLanguage l, String text, String expected) {
        does(l, text, expected);
        assertFalse(text, parse(l, text).ask);
    }

    private void asks(VoiceLanguage l, String text, String expected) {
        does(l, text, expected);
        assertTrue(text, parse(l, text).ask);
    }

    @Test
    public void lightInTheLivingRoomInEveryLanguage() {
        String on = "Turn on: Ceiling Light", off = "Turn off: Ceiling Light";
        doesAtOnce(VoiceLanguage.EN, "Turn on the light in the living room.", on);
        doesAtOnce(VoiceLanguage.EN, "Turn the living room light off", off);
        doesAtOnce(VoiceLanguage.ES, "Enciende la luz del salón.", on);
        doesAtOnce(VoiceLanguage.ES, "Apaga la luz de la sala.", off);
        doesAtOnce(VoiceLanguage.RU, "Включи свет в гостиной.", on);
        doesAtOnce(VoiceLanguage.RU, "Выключи свет в гостиной.", off);
        doesAtOnce(VoiceLanguage.ZH, "打开客厅的灯。", on);
        doesAtOnce(VoiceLanguage.ZH, "关掉客厅的灯。", off);
        doesAtOnce(VoiceLanguage.JA, "リビングの電気をつけて", on);
        doesAtOnce(VoiceLanguage.JA, "リビングの電気を消して", off);
        doesAtOnce(VoiceLanguage.KO, "거실 불 켜 줘", on);
        doesAtOnce(VoiceLanguage.KO, "거실 불 꺼 줘", off);
    }

    @Test
    public void examplesOnTheScreenWork() {
        String lamps = ": Ceiling Light, Pantry Light, Nightstand";
        for (VoiceLanguage l : VoiceLanguage.values()) {
            does(l, l.examples[0], "Turn on: Ceiling Light");
            does(l, l.examples[1], "Brightness 50%" + lamps);
            doesAtOnce(l, l.examples[2], "Open: Curtain");
            doesAtOnce(l, l.examples[3], "22 °C: Air Conditioner");
            // The air conditioner has no brand in this test.
            doesAtOnce(l, l.examples[4], "Turn off: Ceiling Light, TV Plug, Pantry Light, Nightstand");
        }
    }

    @Test
    public void soundsAlikeIsEnough() {
        doesAtOnce(VoiceLanguage.ZH, "打开创连", "Open: Curtain");
        doesAtOnce(VoiceLanguage.ZH, "關上臥室的創聯", "Close: Curtain");
        asks(VoiceLanguage.RU, "Открыл штору в спальни.", "Open: Curtain");
        does(VoiceLanguage.ES, "Pon la idea condicionado a 22 grados", "22 °C: Air Conditioner");
        does(VoiceLanguage.ES, "abre la cotina", "Open: Curtain");
        does(VoiceLanguage.ES, "apaga la luz de la cocina", "Turn off: Pantry Light");
        does(VoiceLanguage.JA, "フラグをつけて", "Turn on: TV Plug");
    }

    @Test
    public void namesOfDevices() {
        doesAtOnce(VoiceLanguage.EN, "Turn on the TV plug", "Turn on: TV Plug");
        doesAtOnce(VoiceLanguage.EN, "Turn on the coffee maker", "Press: Coffee Maker");
        doesAtOnce(VoiceLanguage.EN, "Set the nightstand to 30 percent", "Brightness 30%: Nightstand");
        add(DeviceType.LAMP, "Лампа Маши", "Bedroom");
        doesAtOnce(VoiceLanguage.RU, "Выключи лампу Маши", "Turn off: Лампа Маши");
    }

    @Test
    public void numbersAsWords() {
        does(VoiceLanguage.EN, "Set the air conditioner to twenty two degrees", "22 °C: Air Conditioner");
        does(VoiceLanguage.RU, "Включи кондиционер на двадцать два градуса", "22 °C: Air Conditioner");
        does(VoiceLanguage.ES, "Pon el aire acondicionado a veintidós grados", "22 °C: Air Conditioner");
        does(VoiceLanguage.ZH, "空调调到二十二度", "22 °C: Air Conditioner");
        does(VoiceLanguage.ZH, "把窗帘开到百分之四十", "Open to 40%: Curtain");
        does(VoiceLanguage.JA, "エアコンを二十二度にして", "22 °C: Air Conditioner");
        does(VoiceLanguage.KO, "에어컨 이십이 도로 맞춰 줘", "22 °C: Air Conditioner");
        does(VoiceLanguage.KO, "에어컨 20이도로 맞춰 줘", "22 °C: Air Conditioner");
        does(VoiceLanguage.KO, "에어컨 20도로 맞춰 줘", "20 °C: Air Conditioner");
    }

    @Test
    public void brighterDarkerAndColour() {
        doesAtOnce(VoiceLanguage.EN, "Make the ceiling light brighter", "Brightness 100%: Ceiling Light");
        doesAtOnce(VoiceLanguage.ZH, "把客厅的灯调暗一点", "Brightness 60%: Ceiling Light");
        doesAtOnce(VoiceLanguage.RU, "Сделай свет в гостиной теплее", "Warm light: Ceiling Light");
    }

    @Test
    public void lightMeansTheOneInThisRoom() {
        VoiceCommand c = parser.parse("Turn on the light", VoiceLanguage.EN, rooms, devices, "Kitchen");
        assertEquals("Turn on: Pantry Light", c.summary);
        assertFalse(c.ask);
        // On My Home it could be any of them; "all" says it clearly.
        asks(VoiceLanguage.EN, "Turn on the light", "Turn on: Ceiling Light, Pantry Light, Nightstand");
        doesAtOnce(VoiceLanguage.EN, "Turn on all the lights", "Turn on: Ceiling Light, Pantry Light, Nightstand");
    }

    @Test
    public void asksOrRefusesWhenMisheard() {
        // The word for the lamp was not understood: do not switch the whole room at once.
        asks(VoiceLanguage.RU, "включи ланку в спальне", "Turn on: Nightstand");
        assertNotNull(parse(VoiceLanguage.ZH, "1度空调").problem);
        assertNotNull(parse(VoiceLanguage.EN, "Turn on the light in the garage").problem);
        assertNotNull(parse(VoiceLanguage.EN, "Turn on").problem);
        assertNotNull(parse(VoiceLanguage.EN, "Set the coffee maker to 50%").problem);
        assertNotNull(parse(VoiceLanguage.EN, "").problem);
        assertNotNull(parse(VoiceLanguage.EN, "What is the weather like today?").problem);
        assertNotNull(parse(VoiceLanguage.ZH, "今天天气怎么样").problem);
        assertNotNull(parse(VoiceLanguage.JA, "今日の天気はどうですか").problem);
        assertNotNull(parse(VoiceLanguage.KO, "오늘 날씨 어때").problem);
        assertNotNull(parse(VoiceLanguage.RU, "Какая сегодня погода?").problem);
        assertNotNull(parse(VoiceLanguage.ES, "¿Qué tiempo hace hoy?").problem);
    }

    @Test
    public void deviceThatIsNotSetUp() {
        devices.get(1).tuyaId = "";
        assertEquals("Not set up yet: TV Plug.", parse(VoiceLanguage.EN, "Turn on the TV plug").problem);
    }

    @Test
    public void hexTextOfTheRecognizer() {
        assertEquals("窗 켜", VoiceListener.fromHex(" e7aa97" + "20" + "ecbc9c"));
    }

    @Test
    public void recordingEndsAfterTheSentence() {
        SpeechEnd end = new SpeechEnd();
        float[] quiet = new float[SpeechEnd.BLOCK], loud = new float[SpeechEnd.BLOCK];
        for (int i = 0; i < loud.length; i++) {
            quiet[i] = 0.001f * (i % 2 * 2 - 1);
            loud[i] = 0.1f * (i % 2 * 2 - 1);
        }
        for (int i = 0; i < 20; i++) assertFalse(end.add(quiet, quiet.length)); // thinks for 2 s
        for (int i = 0; i < 15; i++) assertFalse(end.add(loud, loud.length));
        for (int i = 0; i < 5; i++) assertFalse(end.add(quiet, quiet.length)); // a short pause
        for (int i = 0; i < 5; i++) assertFalse(end.add(loud, loud.length));
        int n = 1;
        while (!end.add(quiet, quiet.length)) n++;
        assertEquals(10, n);
        assertTrue(end.heardSpeech());

        SpeechEnd silence = new SpeechEnd();
        n = 1;
        while (!silence.add(quiet, quiet.length)) n++;
        assertEquals(60, n);
        assertFalse(silence.heardSpeech());
    }
}
