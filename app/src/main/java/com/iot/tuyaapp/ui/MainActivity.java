package com.iot.tuyaapp.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.View;
import android.widget.TextView;

import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;

import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.navigation.NavigationView;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.AppLock;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.service.HomeService;
import com.iot.tuyaapp.tuya.TuyaAccount;
import com.iot.tuyaapp.util.NotificationHelper;

import java.util.Locale;

public class MainActivity extends BaseActivity {
    public static final String EXTRA_TAB = "tab";
    public static final int TAB_HOME = 0;
    public static final int TAB_ALARMS = 1;
    public static final int TAB_PROFILE = 2;

    private BottomNavigationView nav;
    private DrawerLayout drawer;
    private NavigationView drawerNav;
    private MaterialToolbar toolbar;
    private HomeRepository repo;
    private DeviceController controller;
    private final HomeRepository.Listener badgeListener = this::updateBadge;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Session session = new Session(this);
        String user = session.currentUser();
        if (user == null || (!session.isDemo() && !session.isLocal() && !TuyaAccount.isSignedIn())) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        repo = HomeRepository.get(this);
        repo.open(user, session.isDemo());
        controller = Controllers.get(this);
        Context app = getApplicationContext();
        repo.setAlarmListener((alarm, device) -> NotificationHelper.showAlarm(app, alarm));
        HomeService.update(this);

        setContentView(R.layout.activity_main);
        nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            show(item.getItemId());
            return true;
        });
        setUpDrawer(session.displayName());
        if (savedInstanceState == null) {
            selectTab(getIntent().getIntExtra(EXTRA_TAB, TAB_HOME));
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (nav != null && intent.hasExtra(EXTRA_TAB)) {
            selectTab(intent.getIntExtra(EXTRA_TAB, TAB_HOME));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (repo == null) return;
        repo.addListener(badgeListener);
        updateBadge();
        controller.startUpdates();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (repo == null) return;
        repo.removeListener(badgeListener);
        controller.stopUpdates();
    }

    public void selectTab(int tab) {
        int id = tab == TAB_ALARMS ? R.id.nav_alarms : tab == TAB_PROFILE ? R.id.nav_profile : R.id.nav_home;
        if (nav.getSelectedItemId() == id) {
            show(id);
        } else {
            nav.setSelectedItemId(id);
        }
    }

    private void show(int itemId) {
        Fragment f;
        if (itemId == R.id.nav_alarms) {
            f = new AlarmsFragment();
            drawerNav.setCheckedItem(R.id.drawer_alarms);
        } else if (itemId == R.id.nav_profile) {
            f = new ProfileFragment();
            drawerNav.setCheckedItem(R.id.drawer_profile);
        } else {
            f = new RoomsFragment();
            drawerNav.setCheckedItem(R.id.drawer_rooms);
        }
        getSupportFragmentManager().beginTransaction().replace(R.id.container, f).commit();
    }

    /** Top bar of a page in edit or layout mode: a cross that closes it (as Back does) and this title. Null: the normal bar. */
    void setEditTitle(String title) {
        boolean editing = title != null;
        toolbar.setTitle(editing ? title : "My Home");
        toolbar.setNavigationIcon(editing ? R.drawable.ic_close : R.drawable.ic_menu);
        toolbar.setNavigationContentDescription(editing ? "Close" : "Open navigation menu");
        toolbar.setNavigationOnClickListener(v -> {
            if (editing) onBackPressed();
            else drawer.openDrawer(GravityCompat.START);
        });
        drawer.setDrawerLockMode(editing ? DrawerLayout.LOCK_MODE_LOCKED_CLOSED : DrawerLayout.LOCK_MODE_UNLOCKED);
    }

    Menu toolbarMenu() {
        return toolbar.getMenu();
    }

    /** Side navigation drawer, opened with the menu button in the top bar or by swiping from the left edge. */
    private void setUpDrawer(String name) {
        drawer = findViewById(R.id.drawer);
        drawerNav = findViewById(R.id.drawerNav);
        toolbar = findViewById(R.id.toolbar);
        setEditTitle(null);

        View header = drawerNav.getHeaderView(0);
        ((TextView) header.findViewById(R.id.navAvatar)).setText(
                name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT));
        ((TextView) header.findViewById(R.id.navName)).setText(name);

        drawerNav.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            drawer.closeDrawer(GravityCompat.START);
            if (id == R.id.drawer_rooms) {
                selectTab(TAB_HOME);
            } else if (id == R.id.drawer_alarms) {
                selectTab(TAB_ALARMS);
            } else if (id == R.id.drawer_profile) {
                selectTab(TAB_PROFILE);
            } else if (id == R.id.drawer_voice) {
                startActivity(VoiceActivity.intent(this, null));
                return false;
            } else if (id == R.id.drawer_add_room) {
                selectTab(TAB_HOME);
                Dialogs.addRoom(this, repo, room -> startActivity(RoomActivity.intent(this, room.id)));
                return false;
            } else if (id == R.id.drawer_signal_log) {
                startActivity(SignalLogActivity.intent(this, null));
                return false;
            } else if (id == R.id.drawer_manage_rooms) {
                startActivity(ManageRoomsActivity.intent(this));
                return false;
            } else if (id == R.id.drawer_room_info) {
                startActivity(ShareActivity.rooms(this));
                return false;
            } else if (id == R.id.drawer_mesh_keys) {
                startActivity(ShareActivity.keys(this));
                return false;
            } else if (id == R.id.drawer_settings) {
                startActivity(SettingsActivity.intent(this));
                return false;
            } else if (id == R.id.drawer_help) {
                startActivity(HelpActivity.intent(this));
                return false;
            } else if (id == R.id.drawer_sign_out) {
                Dialogs.confirm(this, "Sign out?", "You can sign in again at any time.", "Sign out", this::signOut);
                return false;
            }
            return true;
        });
    }

    @Override
    public void onBackPressed() {
        if (drawer != null && drawer.isDrawerOpen(GravityCompat.START)) {
            drawer.closeDrawer(GravityCompat.START);
        } else {
            super.onBackPressed();
        }
    }

    private void updateBadge() {
        int n = repo.unacknowledgedCount();
        BadgeDrawable badge = nav.getOrCreateBadge(R.id.nav_alarms);
        badge.setVisible(n > 0);
        badge.setNumber(n);

        int rooms = repo.getRooms().size();
        int devices = repo.getAllDevices().size();
        ((TextView) drawerNav.getHeaderView(0).findViewById(R.id.navStats)).setText(String.format(Locale.US,
                "%d room%s · %d device%s · %d new alarm%s", rooms, rooms == 1 ? "" : "s",
                devices, devices == 1 ? "" : "s", n, n == 1 ? "" : "s"));
    }

    /** Called from the profile screen. */
    public void signOut() {
        signOut(this);
    }

    /** Also turns the app lock off: the next user does not know its PIN. */
    static void signOut(Activity from) {
        Session session = new Session(from);
        Controllers.reset();
        HomeRepository.get(from).close();
        if (!session.isDemo() && !session.isLocal()) TuyaAccount.signOut();
        session.end();
        HomeService.update(from); // stops it
        NotificationHelper.removeAll(from);
        new AppLock(from).clear();
        from.startActivity(new Intent(from, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
}
