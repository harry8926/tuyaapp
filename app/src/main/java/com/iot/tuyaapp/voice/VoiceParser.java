package com.iot.tuyaapp.voice;

import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.model.Room;
import com.iot.tuyaapp.voice.SoundText.Hit;
import com.iot.tuyaapp.voice.VoiceCommand.Op;
import com.iot.tuyaapp.voice.VoiceWords.Action;
import com.iot.tuyaapp.voice.VoiceWords.Place;
import com.iot.tuyaapp.voice.VoiceWords.Thing;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Understands commands such as "turn off the light in the kitchen". It looks for an action, a number, a room and a
 * device; the order of the words does not matter. Devices and rooms are found by the names the user gave them, and by
 * general words ("lamp", "bedroom") in the spoken language, also when the names are in another language.
 */
public final class VoiceParser {
    /** Below this the words sounded only similar, and the user is asked. */
    private static final double SURE = 0.85;
    /** A phrase and its opposite that fit nearly equally well. */
    private static final double TOO_CLOSE = 0.07;
    private static final int STEP_PERCENT = 20;
    /** Other temperatures were surely misheard. */
    private static final int MIN_TEMPERATURE = 10, MAX_TEMPERATURE = 40;

    private final SoundText sound;

    /** @param pinyin gives the reading of one Chinese character */
    public VoiceParser(UnaryOperator<String> pinyin) {
        sound = new SoundText(pinyin);
    }

    /** @param here ID of the room on the screen, or null */
    public VoiceCommand parse(String heard, VoiceLanguage language, List<Room> rooms, List<Device> devices, String here) {
        List<String> text = sound.parts(digits(heard, language));

        Map<Action, Hit> actions = new EnumMap<>(Action.class);
        Action action = null;
        for (Map.Entry<Action, String[]> e : VoiceWords.actions(language).entrySet()) {
            Hit h = sound.find(text, e.getValue());
            if (h == null) continue;
            actions.put(e.getKey(), h);
            if (action == null || h.weight() > actions.get(action).weight()) action = e.getKey();
        }
        double sure = 1;
        if (action != null) {
            Hit h = actions.get(action), opposite = actions.get(opposite(action));
            if (opposite != null && opposite.weight() > (1 - TOO_CLOSE) * h.weight()) {
                return VoiceCommand.problem("It was not clear what to do. Please say it again.");
            }
            SoundText.use(text, h);
            if (action == Action.SET) action = null;
            else sure = h.score;
        }

        // "Cortina" (curtain) also sounds like "cocina" (kitchen): what fits a kind of device better is no room.
        Hit likeRoom = null;
        for (Room r : rooms) likeRoom = better(likeRoom, sound.find(text, r.name));
        for (String[] words : VoiceWords.places(language).values()) likeRoom = better(likeRoom, sound.find(text, words));
        List<String> noThings = new ArrayList<>(text);
        for (Map.Entry<Thing, String[]> e : VoiceWords.things(language).entrySet()) {
            Hit h = sound.find(noThings, e.getValue());
            if (h != null && (h.score == 1 || likeRoom != null && h.start < likeRoom.end && likeRoom.start < h.end
                    && h.weight() > likeRoom.weight())) SoundText.use(noThings, h);
        }

        // Which room. A name the user gave wins over the general word.
        List<Room> in = new ArrayList<>();
        Hit roomHit = null;
        for (Room r : rooms) {
            Hit h = sound.find(noThings, r.name);
            if (h == null || roomHit != null && h.weight() < roomHit.weight()) continue;
            if (roomHit != null && h.weight() > roomHit.weight()) in.clear();
            roomHit = h;
            in.add(r);
        }
        Place place = null;
        for (Map.Entry<Place, String[]> e : VoiceWords.places(language).entrySet()) {
            Hit h = sound.find(noThings, e.getValue());
            if (h == null || roomHit != null && h.weight() <= roomHit.weight()) continue;
            roomHit = h;
            place = e.getKey();
        }
        if (place != null) {
            in.clear();
            for (Room r : rooms) if (isPlace(r.name, place)) in.add(r);
        }

        // Which device: by name, or by kind.
        List<Device> named = new ArrayList<>();
        Hit nameHit = null;
        for (Device d : devices) {
            Hit h = sound.find(text, d.name);
            if (h == null || nameHit != null && h.weight() < nameHit.weight()) continue;
            if (nameHit != null && h.weight() > nameHit.weight()) named.clear();
            nameHit = h;
            named.add(d);
        }
        // "Bedroom Climate" is a device, although it contains the name of a room.
        boolean roomIsPartOfName = nameHit != null && roomHit != null && nameHit.start <= roomHit.start && nameHit.end >= roomHit.end
                && nameHit.length > roomHit.length;
        if (roomHit != null && !roomIsPartOfName) {
            if (in.isEmpty()) return VoiceCommand.problem("Your home has no such room.");
            sure = Math.min(sure, roomHit.score);
            SoundText.use(text, roomHit);
        } else {
            in.clear();
        }
        Hit all = sound.find(text, VoiceWords.things(language).get(Thing.ALL));
        Thing thing = null;
        Hit thingHit = null;
        for (Map.Entry<Thing, String[]> e : VoiceWords.things(language).entrySet()) {
            Hit h = e.getKey() == Thing.ALL ? null : sound.find(text, e.getValue());
            if (h == null || thingHit != null && h.weight() <= thingHit.weight()) continue;
            thingHit = h;
            thing = e.getKey();
        }
        if (nameHit != null && (overlapsUsed(text, nameHit)
                || thingHit != null && thingHit.weight() > nameHit.weight() || all != null && thingHit != null)) nameHit = null;

        int[] number = null;
        List<Device> targets = new ArrayList<>();
        boolean vague = false;
        if (nameHit != null) {
            for (Device d : named) if (in.isEmpty() || isIn(d, in)) targets.add(d);
            if (targets.isEmpty()) targets.addAll(named);
            vague = targets.size() > 1;
            sure = Math.min(sure, nameHit.score);
            SoundText.use(text, nameHit);
            number = number(text);
        } else {
            number = number(text);
            // "Brighter" and "50 %" can only mean lamps.
            if (thing == null && all == null && (action == Action.UP || action == Action.DOWN || number != null && number[1] == 1)) {
                thing = Thing.LIGHT;
                vague = true;
            }
            if (thing == null && all == null && in.isEmpty()) {
                return VoiceCommand.problem(action == null ? "No command was recognized."
                        : "Which device? Say its name, or for example the room.");
            }
            if (thingHit != null) sure = Math.min(sure, thingHit.score);
            if (thing == null && all != null) sure = Math.min(sure, all.score);
            // Only a room: maybe the word for the device was not understood.
            if (thing == null && all == null) sure = 0;
            targets = ofKind(thing, devices, in);
            if (in.isEmpty() && all == null) {
                List<Device> near = new ArrayList<>();
                for (Device d : targets) if (d.roomId != null && d.roomId.equals(here)) near.add(d);
                if (!near.isEmpty()) targets = near;
                else vague |= targets.size() > 1;
            }
            if (targets.isEmpty()) return VoiceCommand.problem("No such device" + (in.isEmpty() ? "." : " in " + in.get(0).name + "."));
        }
        if (action == null && number == null) return VoiceCommand.problem("What should it do? For example: turn on, turn off, 50%.");

        return build(action, number, targets, nameHit == null && thing == null, sure, vague);
    }

    // ------------------------------------------------------------------ command

    private VoiceCommand build(Action action, int[] number, List<Device> targets, boolean everything, double sure, boolean vague) {
        VoiceCommand c = new VoiceCommand();
        StringBuilder text = new StringBuilder();
        List<String> without = new ArrayList<>(), notSetUp = new ArrayList<>();
        String last = null;
        for (Device d : targets) {
            if (!d.isSetUp()) {
                notSetUp.add(d.name);
                continue;
            }
            VoiceCommand.Step s = everything ? powerOnly(d, action) : step(d, action, number);
            if (s == null) {
                without.add(d.name);
                continue;
            }
            c.steps.add(s);
            String what = describe(s);
            if (!what.equals(last)) text.append(text.length() == 0 ? "" : "\n").append(what).append(": ").append(d.name);
            else text.append(", ").append(d.name);
            last = what;
        }
        if (c.steps.isEmpty()) {
            if (everything) return VoiceCommand.problem("No device there can do this.");
            return VoiceCommand.problem(without.isEmpty() ? "Not set up yet: " + String.join(", ", notSetUp) + "."
                    : String.join(", ", without) + " cannot do this.");
        }
        c.summary = text.toString();
        c.ask = sure < SURE || vague && c.steps.size() > 1;
        return c;
    }

    /** "Everything" and whole rooms: only what the buttons "All on" and "All off" switch as well. */
    private static VoiceCommand.Step powerOnly(Device d, Action action) {
        boolean on = action == Action.ON, off = action == Action.OFF || action == Action.CLOSE;
        if (!on && !off || !d.has(Caps.POWER) || d.isRemote() && !d.hasBrand()) return null;
        return new VoiceCommand.Step(d.id, Op.POWER, on ? 1 : 0);
    }

    private static VoiceCommand.Step step(Device d, Action action, int[] number) {
        Op op = null;
        int value = 0;
        boolean opens = action == Action.ON || action == Action.OPEN, closes = action == Action.OFF || action == Action.CLOSE;
        if (d.has(Caps.CURTAIN) || d.type == DeviceType.CURTAIN) {
            if (number != null && d.has(Caps.POSITION)) {
                op = Op.POSITION;
                value = Math.min(100, number[0]);
            } else if (number == null) {
                op = opens || action == Action.UP ? Op.CURTAIN_OPEN : closes || action == Action.DOWN ? Op.CURTAIN_CLOSE
                        : action == Action.STOP ? Op.CURTAIN_STOP : null;
            }
        } else if (d.type == DeviceType.AIR_CONDITIONER) {
            int temp = d.ir.optInt("temp", 24);
            if (closes) {
                op = Op.POWER;
            } else if (number != null) {
                if (number[1] == 1 || number[0] < MIN_TEMPERATURE || number[0] > MAX_TEMPERATURE) return null;
                op = Op.TEMPERATURE;
                value = number[0];
            } else if (action == Action.UP || action == Action.WARM || action == Action.DOWN || action == Action.COLD) {
                op = Op.TEMPERATURE;
                value = temp + (action == Action.UP || action == Action.WARM ? 1 : -1);
            } else if (opens) {
                op = Op.POWER;
                value = 1;
            }
        } else if (closes && d.has(Caps.POWER)) {
            op = Op.POWER;
        } else if (number != null && d.has(Caps.DIM)) {
            op = Op.BRIGHTNESS;
            value = Math.max(1, Math.min(100, number[0]));
        } else if ((action == Action.UP || action == Action.DOWN) && d.has(Caps.DIM)) {
            op = Op.BRIGHTNESS;
            value = Math.max(1, Math.min(100, d.brightness + (action == Action.UP ? STEP_PERCENT : -STEP_PERCENT)));
        } else if ((action == Action.WARM || action == Action.NEUTRAL || action == Action.COLD) && d.has(Caps.CCT)) {
            op = Op.LIGHT_COLOUR;
            value = action == Action.WARM ? 0 : action == Action.NEUTRAL ? 1 : 2;
        } else if (opens && d.has(Caps.POWER)) {
            op = Op.POWER;
            value = 1;
        } else if (d.has(Caps.PRESS) && (opens || closes || action == Action.PRESS)) {
            op = Op.PRESS;
        } else if (d.type == DeviceType.TV && (opens || closes)) {
            op = Op.POWER_KEY;
        }
        return op == null ? null : new VoiceCommand.Step(d.id, op, value);
    }

    private static String describe(VoiceCommand.Step s) {
        switch (s.op) {
            case POWER:
                return s.value == 1 ? "Turn on" : "Turn off";
            case POWER_KEY:
                return "Press the power key";
            case BRIGHTNESS:
                return "Brightness " + s.value + "%";
            case LIGHT_COLOUR:
                return Device.CCT_NAMES[s.value] + " light";
            case CURTAIN_OPEN:
                return "Open";
            case CURTAIN_CLOSE:
                return "Close";
            case CURTAIN_STOP:
                return "Stop";
            case POSITION:
                return "Open to " + s.value + "%";
            case TEMPERATURE:
                return s.value + " °C";
            default:
                return "Press";
        }
    }

    // ------------------------------------------------------------------ devices and rooms

    private static Action opposite(Action a) {
        switch (a) {
            case ON:
                return Action.OFF;
            case OFF:
                return Action.ON;
            case OPEN:
                return Action.CLOSE;
            case CLOSE:
                return Action.OPEN;
            case UP:
                return Action.DOWN;
            case DOWN:
                return Action.UP;
            case WARM:
                return Action.COLD;
            case COLD:
                return Action.WARM;
            default:
                return null;
        }
    }

    private static Hit better(Hit a, Hit b) {
        return a == null || b != null && b.weight() > a.weight() ? b : a;
    }

    private static boolean overlapsUsed(List<String> text, Hit h) {
        for (int i = h.start; i < h.end; i++) if (text.get(i) == null) return true;
        return false;
    }

    private static boolean isIn(Device d, List<Room> rooms) {
        for (Room r : rooms) if (r.id.equals(d.roomId)) return true;
        return false;
    }

    /** @param thing null: every device */
    private List<Device> ofKind(Thing thing, List<Device> devices, List<Room> rooms) {
        List<Device> found = new ArrayList<>();
        for (Device d : devices) {
            if ((rooms.isEmpty() || isIn(d, rooms)) && (thing == null || isKind(d, thing))) found.add(d);
        }
        if (found.isEmpty() && thing == Thing.LIGHT) return ofKind(Thing.SWITCH, devices, rooms); // it often switches the ceiling lamp
        return found;
    }

    /** By type, or a relay that the user called "Garden lamp". */
    private boolean isKind(Device d, Thing thing) {
        switch (d.type) {
            case LAMP:
                return thing == Thing.LIGHT;
            case SMART_PLUG:
                return thing == Thing.PLUG;
            case CURTAIN_MOTOR:
            case CURTAIN:
                return thing == Thing.CURTAIN;
            case AIR_CONDITIONER:
                return thing == Thing.AIR_CONDITIONER;
            case TV:
                return thing == Thing.TV;
            case WALL_SWITCH:
            case RELAY:
                if (thing == Thing.SWITCH) return true;
                break;
            default:
                return false;
        }
        for (VoiceLanguage l : VoiceLanguage.values()) if (contains(d.name, VoiceWords.things(l).get(thing))) return true;
        return false;
    }

    private boolean isPlace(String roomName, Place place) {
        for (VoiceLanguage l : VoiceLanguage.values()) if (contains(roomName, VoiceWords.places(l).get(place))) return true;
        return false;
    }

    private boolean contains(String name, String[] words) {
        Hit h = sound.find(sound.parts(name), words);
        return h != null && h.score == 1;
    }

    // ------------------------------------------------------------------ numbers

    /** The first number, as {value, 1 when it is a percentage}; or null. */
    private static int[] number(List<String> text) {
        for (int i = 0; i < text.size(); i++) {
            String s = text.get(i);
            if (s == null || !s.matches("\\d{1,3}")) continue;
            return new int[]{Integer.parseInt(s), text.contains("%") ? 1 : 0};
        }
        return null;
    }

    private static final Pattern PERCENT = Pattern.compile("per ?cent|por ciento|процент\\p{L}*|パーセント|퍼센트|프로(?!젝)");
    private static final Pattern CHINESE_PERCENT = Pattern.compile("百分之(\\d+)");
    private static final Pattern HAN_NUMBER = Pattern.compile("[零〇一二两兩三四五六七八九十百]{2,}|[一二两兩三四五六七八九十百](?=度|パーセント)");
    private static final Pattern KOREAN_NUMBER = Pattern.compile("([이삼사오육칠팔구]?)십\\s*([일이삼사오육칠팔구]?)(?=\\s*(도|퍼센트|프로))");
    private static final String KOREAN_DIGITS = "일이삼사오육칠팔구";

    private static final Pattern TENS_AND_ONES = Pattern.compile("(?iu)(?<!\\d)([2-9])0[ -]?(?:y )?(\\p{L}+)");
    private static final String[][] ONES = {
            {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine"},
            {"uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve"},
            {"один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять"},
    };
    private static final String[][] TENS = {
            {"ten", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"},
            {"diez", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa"},
            {"десять", "двадцать", "тридцать", "сорок", "пятьдесят", "шестьдесят", "семьдесят", "восемьдесят", "девяносто"},
            {"cien", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete", "veintiocho"},
    };

    /** The recognizer usually writes numbers as digits; here the ones it wrote as words follow. */
    static String digits(String heard, VoiceLanguage language) {
        String s = heard;
        if (language == VoiceLanguage.ZH || language == VoiceLanguage.JA) {
            Matcher m = HAN_NUMBER.matcher(s);
            StringBuffer out = new StringBuffer();
            while (m.find()) m.appendReplacement(out, String.valueOf(han(m.group())));
            s = m.appendTail(out).toString();
            s = CHINESE_PERCENT.matcher(s).replaceAll("$1%");
        } else if (language == VoiceLanguage.KO) {
            Matcher m = KOREAN_NUMBER.matcher(s);
            StringBuffer out = new StringBuffer();
            while (m.find()) {
                int tens = m.group(1).isEmpty() ? 1 : KOREAN_DIGITS.indexOf(m.group(1)) + 1;
                int ones = m.group(2).isEmpty() ? 0 : KOREAN_DIGITS.indexOf(m.group(2)) + 1;
                m.appendReplacement(out, String.valueOf(10 * tens + ones));
            }
            s = m.appendTail(out).toString();
        } else {
            for (String[] words : TENS) {
                for (int i = 0; i < words.length; i++) {
                    int value = words == TENS[3] ? i == 0 ? 100 : 20 + i : 10 * (i + 1);
                    s = s.replaceAll("(?iu)(?<!\\p{L})" + words[i] + "(?!\\p{L})", String.valueOf(value));
                }
            }
            s = s.replaceAll("(?iu)(?<!\\p{L})(one hundred|a hundred|сто)(?!\\p{L})", "100");
        }
        Matcher m = TENS_AND_ONES.matcher(s); // "20 two", and "20이" from the recognizer
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int one = language != VoiceLanguage.KO ? 0 : KOREAN_DIGITS.indexOf(m.group(2).charAt(0)) + 1;
            String rest = one > 0 ? m.group(2).substring(1) : "";
            // "20이도로" is 22 degrees, but "20도" and "20이" without a unit are 20.
            if (one > 0 && !rest.startsWith("도") && !rest.startsWith("퍼센트") && !rest.startsWith("프로")) one = 0;
            for (String[] words : ONES) {
                for (int i = 0; i < words.length; i++) if (words[i].equalsIgnoreCase(m.group(2))) one = i + 1;
            }
            m.appendReplacement(out, one == 0 ? "$0" : m.group(1) + one + rest);
        }
        s = m.appendTail(out).toString();
        return PERCENT.matcher(s).replaceAll("%");
    }

    private static int han(String s) {
        int total = 0, digit = 0;
        for (char c : s.toCharArray()) {
            int d = c == '两' || c == '兩' ? 2 : "零一二三四五六七八九".indexOf(c);
            if (c == '〇') d = 0;
            if (c == '十' || c == '百') {
                total += Math.max(1, digit) * (c == '十' ? 10 : 100);
                digit = 0;
            } else {
                digit = 10 * digit + d;
            }
        }
        return total + digit;
    }
}
