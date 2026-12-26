package com.iot.tuyaapp.voice;

import java.util.EnumMap;
import java.util.Map;

/**
 * What people say for each action, kind of device and room, by language. Phrases are separated by "|".
 * "1B" is what the recognizer often writes for 关闭 (guān bì).
 */
final class VoiceWords {
    /** SET only says that a number follows. */
    enum Action {ON, OFF, OPEN, CLOSE, STOP, UP, DOWN, WARM, NEUTRAL, COLD, PRESS, SET}

    enum Thing {ALL, LIGHT, SWITCH, PLUG, CURTAIN, AIR_CONDITIONER, TV, FAN, PROJECTOR}

    enum Place {LIVING, KITCHEN, BEDROOM, BATHROOM, KIDS, OFFICE, DINING, HALL, GARAGE, BALCONY, GARDEN}

    /** One language: a line per value of the three enums, in their order. */
    private static final class Words {
        final Map<Action, String[]> actions = new EnumMap<>(Action.class);
        final Map<Thing, String[]> things = new EnumMap<>(Thing.class);
        final Map<Place, String[]> places = new EnumMap<>(Place.class);

        Words(String[] a, String[] t, String[] p) {
            for (Action x : Action.values()) actions.put(x, a[x.ordinal()].split("\\|"));
            for (Thing x : Thing.values()) things.put(x, t[x.ordinal()].split("\\|"));
            for (Place x : Place.values()) places.put(x, p[x.ordinal()].split("\\|"));
        }
    }

    private static final Map<VoiceLanguage, Words> ALL = new EnumMap<>(VoiceLanguage.class);

    static {
        ALL.put(VoiceLanguage.EN, new Words(new String[]{
                "turn on|switch on|power on|on",
                "turn off|turn of|switch off|shut off|power off|off",
                "open",
                "close|shut",
                "stop",
                "brighter|turn up|increase|raise",
                "dimmer|darker|dim|turn down|decrease|lower",
                "warm|warmer",
                "neutral",
                "cold|colder|cool|cooler",
                "press|push",
                "set",
        }, new String[]{
                "all|everything|all devices",
                "light|lights|lamp|lamps|bulb|lighting",
                "wall switch|switch|relay",
                "plug|socket|outlet",
                "curtain|curtains|blinds|drapes",
                "air conditioner|air conditioning|aircon|ac",
                "tv|television",
                "fan",
                "projector",
        }, new String[]{
                "living room|lounge", "kitchen", "bedroom", "bathroom|toilet|restroom", "kids room|children's room|nursery",
                "office|study", "dining room", "hall|hallway|corridor", "garage", "balcony", "garden|yard",
        }));
        ALL.put(VoiceLanguage.ZH, new Words(new String[]{
                "打开|开启|开",
                "关闭|关掉|关上|关了|熄灭|关|1B",
                "拉开",
                "拉上|合上",
                "停止|停下|停",
                "调亮|亮一点|亮点|调高",
                "调暗|暗一点|暗点|调低",
                "暖光|暖色|暖一点|热一点",
                "自然光|中性光",
                "冷光|冷色|冷一点|凉一点",
                "按一下|按下|按",
                "调到|调成",
        }, new String[]{
                "所有|全部|所有设备|全都",
                "灯|电灯|灯光|台灯|吊灯",
                "开关",
                "插座|插头",
                "窗帘",
                "空调|冷气",
                "电视|电视机",
                "风扇|电扇",
                "投影仪",
        }, new String[]{
                "客厅", "厨房", "卧室|睡房", "浴室|卫生间|洗手间|厕所", "儿童房", "书房|办公室", "餐厅", "走廊|门厅|玄关", "车库", "阳台", "花园|院子",
        }));
        ALL.put(VoiceLanguage.ES, new Words(new String[]{
                "enciende|encender|encienda|prende|activa",
                "apaga|apagar|apague|desactiva",
                "abre|abrir|abra|sube la persiana",
                "cierra|cerrar|cierre|baja la persiana",
                "para|detén|detener|alto",
                "más brillo|más luz|más brillante|sube el brillo|sube|aumenta",
                "menos brillo|menos luz|más oscuro|baja el brillo|baja|atenúa",
                "luz cálida|cálida|cálido|más cálida|más calor",
                "luz neutra|neutra|neutro",
                "luz fría|fría|frío|más fría|más frío",
                "pulsa|presiona|aprieta",
                "pon|ajusta",
        }, new String[]{
                "todo|todos|todas|todos los dispositivos",
                "luz|luces|lámpara|lámparas|bombilla",
                "interruptor|relé",
                "enchufe|toma",
                "cortina|cortinas|persiana|persianas",
                "aire acondicionado|aire|climatizador",
                "televisor|televisión|tele",
                "ventilador",
                "proyector",
        }, new String[]{
                "salón|sala|sala de estar", "cocina", "dormitorio|habitación|recámara", "baño", "cuarto de los niños|habitación infantil",
                "oficina|despacho|estudio", "comedor", "pasillo|entrada|recibidor", "garaje|cochera", "balcón|terraza", "jardín|patio",
        }));
        ALL.put(VoiceLanguage.RU, new Words(new String[]{
                "включи|включить|включите|зажги",
                "выключи|выключить|выключите|отключи|погаси",
                "открой|открыть|откройте",
                "закрой|закрыть|закройте",
                "стоп|останови|остановить",
                "ярче|светлее|прибавь|увеличь",
                "темнее|тусклее|убавь|уменьши",
                "теплее|тёплый|тёплый свет",
                "нейтральный|нейтральный свет",
                "холоднее|холодный|холодный свет|прохладнее",
                "нажми|нажать",
                "поставь|установи|яркость",
        }, new String[]{
                "всё|все|все устройства|весь",
                "свет|лампа|лампу|лампы|лампочка|лампочку|светильник|люстра|люстру",
                "выключатель|реле",
                "розетка|розетку|розетки",
                "штора|штору|шторы|занавески|жалюзи",
                "кондиционер|кондиционера",
                "телевизор|телек",
                "вентилятор",
                "проектор",
        }, new String[]{
                "гостиная|гостиной|гостиную|зал|зале", "кухня|кухне|кухню", "спальня|спальне|спальню", "ванная|ванной|туалет|туалете",
                "детская|детской", "кабинет|кабинете|офис|офисе", "столовая|столовой", "коридор|коридоре|прихожая|прихожей",
                "гараж|гараже", "балкон|балконе", "сад|саду|двор|дворе",
        }));
        ALL.put(VoiceLanguage.JA, new Words(new String[]{
                "つけて|点けて|つける|オンにして|オン",
                "消して|けして|消す|オフにして|オフ",
                "開けて|あけて|開く|開いて",
                "閉めて|しめて|締めて|閉じて|閉める",
                "止めて|とめて|ストップ",
                "明るく|もっと明るく|上げて",
                "暗く|もっと暗く|下げて",
                "暖かく|暖色|電球色",
                "昼白色|自然な色",
                "涼しく|寒色|昼光色",
                "押して",
                "設定|セット",
        }, new String[]{
                "全部|すべて|全て|みんな",
                "電気|照明|ライト|ランプ|明かり|電灯",
                "スイッチ",
                "プラグ|コンセント",
                "カーテン|ブラインド",
                "エアコン|冷房|暖房",
                "テレビ",
                "扇風機",
                "プロジェクター",
        }, new String[]{
                "リビング|居間", "キッチン|台所", "寝室|ベッドルーム", "お風呂|浴室|トイレ|バスルーム", "子供部屋", "書斎|オフィス|仕事部屋",
                "ダイニング|食堂", "廊下|玄関", "ガレージ|車庫", "ベランダ|バルコニー", "庭",
        }));
        ALL.put(VoiceLanguage.KO, new Words(new String[]{
                "켜 줘|켜줘요|켜|켜기|틀어",
                "꺼 줘|꺼져|까져|까죠|꺼|끄기|꺼 주세요",
                "열어|열기",
                "닫아|닫기",
                "멈춰|정지|스톱",
                "밝게|더 밝게|높여|올려",
                "어둡게|더 어둡게|낮춰|내려",
                "따뜻하게|따뜻한 색|전구색",
                "주백색|자연색",
                "시원하게|차가운 색|주광색",
                "눌러",
                "맞춰|설정",
        }, new String[]{
                "모두|전부|모든|모든 기기",
                "불|조명|전등|램프|라이트",
                "스위치",
                "플러그|콘센트",
                "커튼|블라인드",
                "에어컨|냉방",
                "텔레비전|티비",
                "선풍기",
                "프로젝터",
        }, new String[]{
                "거실", "주방|부엌", "침실|안방", "욕실|화장실", "아이방|아이 방", "서재|사무실", "식당", "복도|현관", "차고", "베란다|발코니", "정원|마당",
        }));
    }

    static Map<Action, String[]> actions(VoiceLanguage l) {
        return ALL.get(l).actions;
    }

    static Map<Thing, String[]> things(VoiceLanguage l) {
        return ALL.get(l).things;
    }

    static Map<Place, String[]> places(VoiceLanguage l) {
        return ALL.get(l).places;
    }

    private VoiceWords() {
    }
}
