package com.pnkx.web.service.intent;

import com.alibaba.fastjson2.JSONObject;

import java.io.IOException;
import java.io.OutputStream;

public interface ConfirmableIntentHandler extends IntentHandler {

    boolean confirm(JSONObject draft, OutputStream out) throws IOException;
}
