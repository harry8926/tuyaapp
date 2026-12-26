package com.iot.tuyaapp.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;

import java.util.Locale;

public class ProfileFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        HomeRepository repo = HomeRepository.get(requireContext());
        Session session = new Session(requireContext());
        String display = session.displayName();

        ((TextView) view.findViewById(R.id.avatar)).setText(
                display.isEmpty() ? "?" : display.substring(0, 1).toUpperCase(Locale.ROOT));
        ((TextView) view.findViewById(R.id.profileName)).setText(display);
        ((TextView) view.findViewById(R.id.profileUser)).setText(session.isDemo() ? "Demo without an account"
                : session.isLocal() ? "Account on this phone, no internet" : "Tuya account");
        ((TextView) view.findViewById(R.id.profileStats)).setText(String.format(Locale.US,
                "%d rooms · %d devices · %d new alarms",
                repo.getRooms().size(), repo.getAllDevices().size(), repo.unacknowledgedCount()));

        view.findViewById(R.id.cardSimulation).setVisibility(session.isDemo() ? View.VISIBLE : View.GONE);
        SwitchCompat sim = view.findViewById(R.id.switchSimulation);
        sim.setChecked(repo.isSimulation());
        sim.setOnCheckedChangeListener((b, checked) -> repo.setSimulation(checked));

        view.findViewById(R.id.btnManageRooms).setOnClickListener(v ->
                startActivity(ManageRoomsActivity.intent(requireContext())));
        view.findViewById(R.id.btnSignOut).setOnClickListener(v ->
                Dialogs.confirm(requireContext(), "Sign out?", "Your home is kept for your next sign-in.",
                        "Sign out", () -> {
                            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).signOut();
                        }));
    }
}
