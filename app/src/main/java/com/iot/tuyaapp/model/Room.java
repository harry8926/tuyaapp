package com.iot.tuyaapp.model;

import org.json.JSONException;
import org.json.JSONObject;

public class Room {
    public String id;
    public String name;
    public int colorIndex;
    /** File name of the background picture (see ui/RoomImages), or "" for the colour. */
    public String image = "";
    public int position;

    public Room(String id, String name, int colorIndex, int position) {
        this.id = id;
        this.name = name;
        this.colorIndex = colorIndex;
        this.position = position;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("colorIndex", colorIndex);
        o.put("position", position);
        o.put("image", image);
        return o;
    }

    public static Room fromJson(JSONObject o) {
        Room r = new Room(o.optString("id"), o.optString("name"), o.optInt("colorIndex"), o.optInt("position"));
        r.image = o.optString("image");
        return r;
    }
}
