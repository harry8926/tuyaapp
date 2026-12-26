package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;

/** Short instructions by topic; a tap on a topic opens or closes it. Works without internet. */
public class HelpActivity extends BaseActivity {
    private static final class Topic {
        final int icon;
        final String title;
        final String text;

        Topic(int icon, String title, String text) {
            this.icon = icon;
            this.title = title;
            this.text = text;
        }
    }

    private static final Topic[] TOPICS = {
            new Topic(R.drawable.ic_add, "Add a device",
                    "1. Open a room.\n"
                            + "2. Tap a device type in the bar at the bottom, or swipe it up.\n"
                            + "3. In its properties, set the device ID: type it, choose it from your Tuya home, or tap \"Pair a new device\". Without internet, tap \"Pair with your own keys\".\n"
                            + "\n"
                            + "To pair, put the device in pairing mode first. Its light then blinks fast.\n"
                            + "\n"
                            + "Buy devices marked \"Bluetooth Mesh\" or \"SIG Mesh\". Wi-Fi and Zigbee devices cannot be paired."),
            new Topic(R.drawable.ic_power, "Turn devices on and off",
                    "Tap the round button on a device to switch it. Tap the device itself for all its controls.\n"
                            + "\n"
                            + "\"All on\" and \"All off\" on My Home switch the whole home. The same buttons inside a room switch only that room.\n"
                            + "\n"
                            + "They switch lamps, wall switches, relays, plugs and air conditioners. TVs and other remotes are left out, because their power key only toggles."),
            new Topic(R.drawable.ic_mic, "Voice commands",
                    "Tap the microphone at the top, on My Home or in a room, and speak. The app stops listening by itself when you are silent. It works without internet, and your voice stays on the phone.\n"
                            + "\n"
                            + "Languages: English, Chinese, Spanish, Russian, Japanese and Korean. Choose yours on the page; it is remembered.\n"
                            + "\n"
                            + "• On and off, brightness (50%, brighter, darker), warm, neutral or cold light\n"
                            + "• Curtains: open, close, stop, or a position in percent\n"
                            + "• Air conditioner: on, off, a temperature, warmer or colder\n"
                            + "• \"All\" or a room: the same devices as \"All on\" and \"All off\"\n"
                            + "\n"
                            + "Say the name of a device, or the kind (light, plug, curtain) and the room. Inside a room, \"the light\" is the one in this room.\n"
                            + "\n"
                            + "When the app is not sure, it shows what it understood and asks first. If it often mishears a device, give the device a short, clear name in your language."),
            new Topic(R.drawable.ic_rooms, "Add, move and delete rooms",
                    "On My Home, tap the pencil at the top.\n"
                            + "\n"
                            + "• Add: tap \"Add room\".\n"
                            + "• Move: hold a room and drag it. Or tap the hand icon at the top and drag rooms by their handle.\n"
                            + "• Delete: tap one or more rooms, then the waste bin. Their devices move to another room.\n"
                            + "\n"
                            + "To rename a room, change its colour or use a picture as its background, tap the three dots on it."),
            new Topic(R.drawable.ic_edit, "Move and delete devices",
                    "• Move: open the room, hold a device and drag it. Or tap the hand icon at the top and drag devices by their handle.\n"
                            + "• Delete: tap the pencil at the top, tap one or more devices, then the waste bin.\n"
                            + "\n"
                            + "A deleted device also leaves your Tuya home. Pair it again to use it again."),
            new Topic(R.drawable.ic_tv, "TV, air conditioner and other remotes",
                    "1. Add an IR hub to the room and pair it by Bluetooth.\n"
                            + "2. Add the TV, air conditioner or other appliance.\n"
                            + "3. In its properties, choose the IR hub and the brand.\n"
                            + "\n"
                            + "If a TV does not react, tap \"Try the next code set\". For other appliances, tap \"Learn a button\", point the original remote at the hub and press the key.\n"
                            + "\n"
                            + "The app shows what it sent last. It cannot know what the appliance really did."),
            new Topic(R.drawable.ic_curtain, "Curtain motor",
                    "Open, stop or close the curtain, or set its position with the slider.\n"
                            + "\n"
                            + "If the position is shown the wrong way round, turn on \"Reverse the position\" in the properties."),
            new Topic(R.drawable.ic_bell, "What is the red point?",
                    "A red point on a room, or next to the picture of a device, is a new alarm, for example an opened door or a device that went offline.\n"
                            + "\n"
                            + "Confirm it on the Alarms page and the point disappears."),
            new Topic(R.drawable.ic_bell, "Alarms while the app is closed",
                    "The app keeps running in the background and shows alarms as notifications, also after the phone was restarted. \"OK\" on the notification confirms the alarm.\n"
                            + "\n"
                            + "The phone must reach the devices: by Bluetooth nearby, or through the internet for devices of a Tuya account with a gateway.\n"
                            + "\n"
                            + "When you leave home and all devices are out of reach, this is no alarm. A device that is missing while others still answer is one, after 20 seconds.\n"
                            + "\n"
                            + "Turn it off, or keep Android from delaying alarms, in \"Settings\"."),
            new Topic(R.drawable.ic_warning, "A device is offline or does not react",
                    "• Check that the device has power.\n"
                            + "• Turn on Bluetooth on the phone and go nearer to the device.\n"
                            + "• From far away you need internet and a Tuya Mesh gateway at home.\n"
                            + "• For infrared, nothing may stand between the hub and the appliance.\n"
                            + "\n"
                            + "\"Signal log\" in the menu shows what the app sent and received."),
            new Topic(R.drawable.ic_person, "Account and internet",
                    "An account needs only a user name and a password. It exists only on this phone and needs no internet. Keep the password safe: it cannot be reset.\n"
                            + "\n"
                            + "The rest is only for apps that offer the switch \"Tuya account\" on the sign-in page:\n"
                            + "\n"
                            + "Accounts of the \"Tuya Smart\" and \"Smart Life\" apps do not work here. Create a new account, and remove your devices from the other app first.\n"
                            + "\n"
                            + "To sign in to the Tuya account on another phone, that phone needs a SIM card or region of the same country.\n"
                            + "\n"
                            + "A Tuya account needs internet to sign in, and to add, rename or delete its devices. Mesh devices near the phone also work without internet, after your home was loaded once."),
            new Topic(R.drawable.ic_qr, "Share rooms and devices",
                    "1. Here: menu > \"Room info\" > \"Show QR code\".\n"
                            + "2. On the other phone: sign in, then menu > \"Room info\" > \"Scan QR code\". Scan all codes if there are several.\n"
                            + "3. Enter the user name and password of the person who shares.\n"
                            + "4. For devices paired with own keys, do the same with menu > \"Mesh keys\". Without the keys, the other phone shows these devices but cannot control them.\n"
                            + "\n"
                            + "Rooms and devices are added; what is already on the other phone stays. Later changes are not sent: share again after a change.\n"
                            + "\n"
                            + "Room pictures and alarms are not shared. Learned remote buttons are only in the file, because they are too long for QR codes. Devices of a Tuya account work only with that account."),
            new Topic(R.drawable.ic_key, "Mesh keys: pair without internet",
                    "The app can create its own keys and pair lamps, wall switches, relays and plugs with them, without internet and without Tuya. Then only phones with these keys can control the devices.\n"
                            + "\n"
                            + "• Pair: in the properties of a device, tap \"Pair with your own keys\".\n"
                            + "• Back up: menu > \"Mesh keys\" > \"Back up to a file\", and the same in \"Room info\". Choose an SD card, a USB stick or the phone's storage. Make a new backup after pairing a device.\n"
                            + "\n"
                            + "A backup or QR code opens only with the user name and password of the person who made it.\n"
                            + "\n"
                            + "Not every product accepts own keys. Only its standard functions work: on/off, brightness and warm/cold light."),
            new Topic(R.drawable.ic_settings, "App lock",
                    "In \"Settings\", turn on \"Ask for a PIN\". If your phone has a fingerprint set up, you can use it too.\n"
                            + "\n"
                            + "Forgot the PIN? Tap \"Forgot PIN?\" on the lock screen. You are signed out and sign in again with your password."),
            new Topic(R.drawable.ic_settings, "Font size and colours",
                    "Open the menu and tap \"Settings\". There are 4 font sizes and 6 colour themes, one of them white.")
    };

    public static Intent intent(Context c) {
        return new Intent(c, HelpActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        LinearLayout list = findViewById(R.id.helpTopics);
        for (Topic t : TOPICS) {
            View card = getLayoutInflater().inflate(R.layout.item_help_topic, list, false);
            ((ImageView) card.findViewById(R.id.helpIcon)).setImageResource(t.icon);
            ((TextView) card.findViewById(R.id.helpTitle)).setText(t.title);
            TextView text = card.findViewById(R.id.helpText);
            text.setText(t.text);
            View arrow = card.findViewById(R.id.helpArrow);
            card.setOnClickListener(v -> {
                boolean open = text.getVisibility() != View.VISIBLE;
                Ui.show(text, open);
                arrow.setRotation(open ? 180 : 0);
            });
            list.addView(card);
        }
    }
}
