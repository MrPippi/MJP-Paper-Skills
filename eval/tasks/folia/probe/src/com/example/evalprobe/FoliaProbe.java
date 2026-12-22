package com.example.evalprobe;

import com.example.probe.Probe;
import org.bukkit.plugin.Plugin;

/** folia (runs on a Folia server): the plugin loads and enables there, and its repeating task really runs. */
public final class FoliaProbe extends Probe {

    @Override
    protected void start() {
        Plugin plugin = Target.plugin();
        check("EvalPlugin loaded on Folia", plugin != null);
        check("EvalPlugin enabled on Folia", plugin != null && plugin.isEnabled());
        later(260L, () -> {
            Object rounds = plugin == null ? null : Target.call("healRounds");
            log("healRounds after 13 s: " + rounds);
            check("at least 2 healing rounds ran in 13 s", rounds instanceof Integer n && n >= 2);
            finish();
        });
    }
}
