package com.lordsbohol.spookyblade;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SpookyBladePlugin extends JavaPlugin implements Listener {

    private static final long PUMPKIN_DURATION_TICKS = 100L; // 5 seconds
    private static final long COOLDOWN_MS = 20_000L;         // 20 seconds

    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, ActivePumpkin> activePumpkins = new HashMap<>();

    private record ActivePumpkin(ItemStack originalHelmet, BukkitTask restoreTask) {}

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (UUID uuid : activePumpkins.keySet().toArray(new UUID[0])) {
            restoreHelmet(uuid);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        if (!isSpookyBlade(weapon)) return;

        if (activePumpkins.containsKey(victim.getUniqueId())) return;

        long now = System.currentTimeMillis();
        long expiresAt = cooldowns.getOrDefault(attacker.getUniqueId(), 0L);

        if (now < expiresAt) {
            double remaining = (expiresAt - now) / 1000.0;
            attacker.sendActionBar(Component.text(
                    String.format("Spooky I Cooldown: %.1fs", remaining),
                    NamedTextColor.GRAY
            ));
            return;
        }

        cooldowns.put(attacker.getUniqueId(), now + COOLDOWN_MS);

        ItemStack currentHelmet = victim.getInventory().getHelmet();
        ItemStack savedHelmet = (currentHelmet != null && currentHelmet.getType() != Material.AIR)
                ? currentHelmet.clone()
                : null;

        ItemStack pumpkin = new ItemStack(Material.CARVED_PUMPKIN);
        ItemMeta meta = pumpkin.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Spooky Pumpkin", NamedTextColor.GOLD));
            meta.addEnchant(Enchantment.BINDING_CURSE, 1, true);
            pumpkin.setItemMeta(meta);
        }
        victim.getInventory().setHelmet(pumpkin);

        attacker.sendActionBar(Component.text("Spooky I activated on " + victim.getName() + "!", NamedTextColor.GOLD));
        victim.sendActionBar(Component.text("Your helmet was replaced with a pumpkin for 5s!", NamedTextColor.GOLD));
        victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_VEX_AMBIENT, 1.0f, 0.8f);

        BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> restoreHelmet(victim.getUniqueId()), PUMPKIN_DURATION_TICKS);
        activePumpkins.put(victim.getUniqueId(), new ActivePumpkin(savedHelmet, task));
    }

    @EventHandler(ignoreCancelled = true)
    public void onHelmetClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!activePumpkins.containsKey(player.getUniqueId())) return;

        if (event.getSlotType() == InventoryType.SlotType.ARMOR && event.getSlot() == 39) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        restoreHelmet(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        ActivePumpkin active = activePumpkins.remove(uuid);
        if (active == null) return;

        active.restoreTask().cancel();

        event.getDrops().removeIf(item -> item.getType() == Material.CARVED_PUMPKIN
                && item.containsEnchantment(Enchantment.BINDING_CURSE));
        if (active.originalHelmet() != null) {
            event.getDrops().add(active.originalHelmet());
        }
    }

    private void restoreHelmet(UUID uuid) {
        ActivePumpkin active = activePumpkins.remove(uuid);
        if (active == null) return;

        active.restoreTask().cancel();
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            player.getInventory().setHelmet(active.originalHelmet());
        }
    }

    private boolean isSpookyBlade(ItemStack item) {
        if (item == null || item.getType() != Material.GOLDEN_SWORD || !item.hasItemMeta()) {
            return false;
        }
        String componentString = item.getItemMeta().getAsComponentString();
        return componentString.contains("spooky_blade:1b") || componentString.contains("\"spooky_blade\":1");
    }
}
