package com.iot.tuyaapp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import com.iot.tuyaapp.R;

/** First screen: the logo and "Continue", which opens the home, or the sign-in page when nobody is signed in. */
public class SplashActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        findViewById(R.id.btnContinue).setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class)); // goes on to the home when signed in
            finish(); // Back does not return here
        });
        if (savedInstanceState == null) {
            View logo = findViewById(R.id.splashLogo);
            logo.setAlpha(0f);
            logo.setScaleX(0.8f);
            logo.setScaleY(0.8f);
            logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(500).start();
        }
    }
}
