// Runs against the assembled fork and the disposable fixture described in README.
import java.util.UUID;
import java.util.concurrent.*;
import java.util.logging.Logger;
import java.sql.*;
import org.black_ixx.playerpoints.*;
import org.black_ixx.playerpoints.manager.DataManager;
import org.black_ixx.playerpoints.libs.rosegarden.config.RoseConfig;
import org.black_ixx.playerpoints.libs.rosegarden.manager.AbstractDataManager.SettingKey;
import org.black_ixx.playerpoints.event.PlayerPointsChangeEvent;
import org.bukkit.Bukkit;
import org.bukkit.plugin.PluginManager;
import static org.mockito.Mockito.*;

public class WalletIT {
    static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("OK " + name);
    }
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args[0]);
        String pass = System.getenv("PP_TEST_PASSWORD");
        PlayerPoints plugin = mock(PlayerPoints.class);
        RoseConfig config = mock(RoseConfig.class);
        when(plugin.getRoseConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("test"));
        when(config.get(SettingKey.MYSQL_SETTINGS_ENABLED)).thenReturn(true);
        when(config.get(SettingKey.MYSQL_SETTINGS_HOSTNAME)).thenReturn("127.0.0.1");
        when(config.get(SettingKey.MYSQL_SETTINGS_PORT)).thenReturn(port);
        when(config.get(SettingKey.MYSQL_SETTINGS_DATABASE)).thenReturn("andline_fixture");
        when(config.get(SettingKey.MYSQL_SETTINGS_USERNAME)).thenReturn("testwallet");
        when(config.get(SettingKey.MYSQL_SETTINGS_PASSWORD)).thenReturn(pass);
        when(config.get(SettingKey.MYSQL_SETTINGS_USE_SSL)).thenReturn(false);
        when(config.get(SettingKey.MYSQL_SETTINGS_POOL_SIZE)).thenReturn(6);
        PluginManager pm = mock(PluginManager.class);
        DataManager db;
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getPluginManager).thenReturn(pm);
            db = new DataManager(plugin);
        }
        when(plugin.getManager(DataManager.class)).thenReturn(db);
        UUID a = UUID.fromString("00000000-0000-3000-8000-000000000001");
        UUID b = UUID.fromString("00000000-0000-3000-8000-000000000002");
        UUID unknown = UUID.randomUUID();
        try (var bukkit = mockStatic(Bukkit.class)) {

            bukkit.when(Bukkit::getPluginManager).thenReturn(pm);
            db.reload();
            org.bukkit.command.CommandSender sender = mock(org.bukkit.command.CommandSender.class);
            var context = new org.black_ixx.playerpoints.libs.rosegarden.command.framework.CommandContext(sender, "points", new String[]{"help"});
            var root = new org.black_ixx.playerpoints.commands.BaseCommand(plugin);
            var help = Class.forName("org.black_ixx.playerpoints.commands.BaseCommand$1");
            var constructor = help.getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            var command = constructor.newInstance(root, plugin, root);
            var hook = help.getDeclaredMethod("sendCustomHelpMessage", context.getClass());
            hook.setAccessible(true);
            hook.invoke(command, context);
            verify(sender).sendMessage(contains("Форк PlayerPoints для ANDLINE"));
            check(true, "help fork attribution");
            PlayerPointsAPI api = new PlayerPointsAPI(plugin);
            check(api.look(a)==100 && db.lookupCachedUUID("testalpha").equals(a), "UUID and case-insensitive exact name");
            check(db.displayBalance(a)==100, "display lookup");
            check(db.findPlayer("testa")==null && db.findPlayer("NoUUID")==null, "no partial match or missing UUID");
            try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:"+port+"/andline_fixture?useSSL=false","testwallet",pass);
                 Statement st = c.createStatement()) {
                st.executeUpdate("UPDATE users SET souls=souls+50 WHERE name='TESTALPHA'");
                check(api.take(a,30) && api.look(a)==120,"site +50 then game -30");
                check(!db.setPointsIfUnchanged(a,42,100) && api.look(a)==120,"stale set rejected");
                check(!api.give(unknown,100) && !api.pay(a,unknown,20) && api.look(a)==120,"missing account");
                check(!api.pay(a,a,10) && !api.pay(a,b,121) && !api.pay(a,b,-5), "invalid transfers");
                check(api.pay(a,b,20) && api.look(a)==100 && api.look(b)==120,"pay");
                check(api.set(b,Integer.MAX_VALUE) && !api.give(b,1) && !api.pay(a,b,1) && api.look(a)==100,"overflow");
                check(!db.offsetAllPoints(10) && api.look(a)==100,"giveall rollback");
                check(api.reset(b) && api.look(b)==0 && db.offsetAllPoints(10) && api.look(a)==110 && api.look(b)==10,"reset and giveall once");
                check(api.getTopSortedPoints(1).get(0).getUniqueId().equals(a),"leaderboard");
                doAnswer(call -> {
                    PlayerPointsChangeEvent e = call.getArgument(0);
                    if (e.getPlayerId().equals(b)) e.setCancelled(true);
                    return null;
                }).when(pm).callEvent(any(PlayerPointsChangeEvent.class));
                check(!api.pay(a,b,20) && api.look(a)==110 && api.look(b)==10,"cancelled payment event");
                ExecutorService pool = Executors.newFixedThreadPool(5);
                try {
                    var jobs = new java.util.ArrayList<Future<?>>();
                    for (int i=0;i<60;i++) {
                        jobs.add(pool.submit(() -> { if (!db.transfer(a,b,1) || !db.transfer(b,a,1)) throw new AssertionError(); }));
                        jobs.add(pool.submit(() -> { if (!db.offsetPoints(a,1)) throw new AssertionError(); }));
                        st.executeUpdate("UPDATE users SET souls=souls+1 WHERE name='TESTALPHA'");
                    }
                    for (Future<?> f:jobs) f.get();
                    check(api.look(a)==230 && api.look(b)==10,"concurrent site, game, opposite transfers");
                    var results = new java.util.ArrayList<Future<Boolean>>();
                    for (int i=0;i<30;i++) results.add(pool.submit(() -> db.offsetPoints(b,-1)));
                    int success = 0;
                    for (Future<Boolean> f:results) if (f.get()) success++;
                    check(success==10 && api.look(b)==0,"concurrent overdraft prevention");
                } finally { pool.shutdownNow(); }
            }
            db.reload();
            check(api.look(a)==230,"reload");
            check(db.setPoints(a,1000) && !db.transfer(a,b,777) && api.look(a)==1000 && api.look(b)==0,
                    "rollback after second write rejected by database");
        } finally { db.disable(); }
        check(!db.offsetPoints(a,1),"disabled wallet fails closed");
    }
}
