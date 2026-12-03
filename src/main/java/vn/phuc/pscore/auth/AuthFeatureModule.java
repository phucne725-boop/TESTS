package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import vn.phuc.pscore.PSCore;

import java.util.Optional;

public final class AuthFeatureModule implements PSCore.FeatureModule {

    private PSCore plugin;

    private AuthSessionManager sessionManager;
    private AuthService authService;
    private AuthFormProviderRegistry providerRegistry;
    private AuthFormCoordinator formCoordinator;

    private AuthLobbyWorldManager worldManager;
    private AuthLobbyStateManager stateManager;
    private AuthLobbyTimeoutManager timeoutManager;
    private AuthLobbyVisibilityService visibilityService;

    private AuthReturnLocationService returnLocationService;

    private PaperDialogFormProvider paperProvider;
    private FloodgateFormProvider floodgateProvider;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;

        initializeAuthentication();
        initializeFormProviders();
        initializeLobby();
        registerListeners();
        registerCommands();

        plugin.getLogger().info(
                "Authentication module enabled."
        );
    }

    private void initializeAuthentication() {
        AuthRepository repository =
                new SqliteAuthRepository(
                        plugin.getDatabaseManager()
                );

        sessionManager = new AuthSessionManager();

        int minLength = plugin.getConfig().getInt(
                "auth.password.min-length",
                6
        );

        int maxLength = plugin.getConfig().getInt(
                "auth.password.max-length",
                64
        );

        if (minLength < 1
                || maxLength < minLength
                || maxLength > 64) {
            throw new IllegalStateException(
                    "Invalid authentication password settings."
            );
        }

        authService = new AuthService(
                repository,
                new Pbkdf2PasswordHasher(),
                new PasswordPolicy(minLength, maxLength),
                sessionManager
        );

        providerRegistry = new AuthFormProviderRegistry();

        formCoordinator = new AuthFormCoordinator(
                plugin,
                authService,
                repository,
                providerRegistry,
                new AuthFormSessionManager(),
                result -> plugin.getLogger().fine(
                        "Authentication form result: "
                                + result.status()
                )
        );
    }

    private void initializeFormProviders() {
        paperProvider = PaperDialogFormProviderFactory.create(plugin);

        if (!paperProvider.isAvailable()) {
            throw new IllegalStateException(
                    "Paper Dialog API is unavailable. "
                            + "Java authentication forms cannot be opened."
            );
        }

        providerRegistry.register(paperProvider);

        Optional<FloodgateFormProvider> floodgate =
                new FloodgateFormProviderFactory().create(plugin);

        floodgateProvider = floodgate.orElseThrow(
                () -> new IllegalStateException(
                        "Floodgate form provider is unavailable. "
                                + "Check that Floodgate and its Cumulus API "
                                + "are installed and enabled."
                )
        );

        providerRegistry.register(floodgateProvider);

        new AuthFormProviderStartupCheck(
                plugin,
                providerRegistry
        ).report();
    }

    private void initializeLobby() {
        AuthLobbySettings settings =
                new AuthLobbySettings(plugin);

        worldManager = new AuthLobbyWorldManager(
                plugin,
                settings
        );

        worldManager.initialize();

        stateManager = new AuthLobbyStateManager();

        timeoutManager = new AuthLobbyTimeoutManager(
                plugin,
                settings,
                stateManager,
                authService::isAuthenticated
        );

        visibilityService = new AuthLobbyVisibilityService(
                plugin,
                worldManager
        );

        returnLocationService = new AuthReturnLocationService(
                new SqlitePlayerLocationRepository(
                        plugin.getDatabaseManager()
                ),
                worldManager
        );
    }

    private void registerListeners() {
        PluginManager manager = plugin.getServer()
                .getPluginManager();

        AuthLobbyProtectionRegistrar.register(
                plugin,
                worldManager,
                stateManager,
                timeoutManager,
                visibilityService,
                authService::isAuthenticated
        );

        manager.registerEvents(
                new AuthFormJoinListener(
                        plugin,
                        authService,
                        stateManager,
                        formCoordinator
                ),
                plugin
        );

        manager.registerEvents(
                new AuthFormCompletionListener(
                        plugin,
                        authService,
                        stateManager,
                        timeoutManager,
                        visibilityService,
                        returnLocationService,
                        formCoordinator
                ),
                plugin
        );

        manager.registerEvents(
                new AuthLocationListener(
                        returnLocationService
                ),
                plugin
        );

        manager.registerEvents(
                new AuthSessionCleanupListener(
                        authService,
                        formCoordinator,
                        providerRegistry,
                        stateManager,
                        timeoutManager
                ),
                plugin
        );
    }

    private void registerCommands() {
        PluginCommand changePassword =
                plugin.getCommand("changepassword");

        if (changePassword == null) {
            throw new IllegalStateException(
                    "Command 'changepassword' is missing from plugin.yml."
            );
        }

        changePassword.setExecutor(
                new ChangePasswordCommand(
                        authService,
                        formCoordinator
                )
        );
    }

    @Override
    public void disable() {
        if (timeoutManager != null) {
            timeoutManager.cancelAll();
        }

        if (formCoordinator != null) {
            formCoordinator.shutdown();
        }

        if (paperProvider != null) {
            paperProvider.shutdown();
        }

        if (floodgateProvider != null) {
            floodgateProvider.shutdown();
        }

        if (providerRegistry != null) {
            providerRegistry.clear();
        }

        if (sessionManager != null) {
            sessionManager.clear();
        }

        if (plugin != null) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                for (Player target : Bukkit.getOnlinePlayers()) {
                    if (!viewer.equals(target)) {
                        viewer.showPlayer(plugin, target);
                    }
                }
            }
        }

        plugin = null;
    }
          }
