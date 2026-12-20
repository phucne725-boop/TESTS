package vn.phuc.pscore.auth;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import vn.phuc.pscore.PSCore;
import vn.phuc.pscore.role.RoleDisplayService;
import vn.phuc.pscore.staff.GhostStateService;

import java.util.Optional;
import java.util.logging.Level;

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
    private AuthChatInputListener chatInputListener;
    private AuthMethodSelectionListener methodSelectionListener;

    @Override
    public void enable(PSCore plugin) {
        this.plugin = plugin;
        initializeAuthentication();
        initializeFormProviders();
        initializeLobby();
        registerListeners();
        registerCommands();
        plugin.getLogger().info("Authentication module enabled.");
    }

    private void initializeAuthentication() {
        AuthRepository repository =
                new SqliteAuthRepository(plugin.getDatabaseManager());

        sessionManager = new AuthSessionManager();

        int minLength = plugin.getConfig().getInt(
                "auth.password.min-length",
                6
        );
        int maxLength = plugin.getConfig().getInt(
                "auth.password.max-length",
                64
        );

        if (minLength < 1 || maxLength < minLength || maxLength > 64) {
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
                        "Authentication form result: " + result.status()
                )
        );
    }

    private void initializeFormProviders() {
        // Paper Dialog is an optional form provider. Test the server API before
        // loading Paper-specific implementation classes: older Paper forks may
        // not expose Dialog, even though private chat authentication is usable.
        if (new PaperDialogApiProbe().isAvailable()) {
            try {
                PaperDialogFormProvider candidate =
                        PaperDialogFormProviderFactory.create(plugin);

                if (candidate.isAvailable()) {
                    paperProvider = candidate;
                    providerRegistry.register(paperProvider);
                    plugin.getLogger().info(
                            "Registered Java authentication provider: paper-dialog."
                    );
                } else {
                    candidate.shutdown();
                    plugin.getLogger().warning(
                            "Paper Dialog provider is unavailable. Java players can still authenticate using the private Chat option."
                    );
                }
            } catch (LinkageError | RuntimeException exception) {
                paperProvider = null;
                plugin.getLogger().log(
                        Level.WARNING,
                        "Could not initialize the optional Paper Dialog provider. "
                                + "PSCore will continue; Java players can authenticate using private Chat input.",
                        exception
                );
            }
        } else {
            plugin.getLogger().warning(
                    "Paper Dialog API is not available on this server. "
                            + "PSCore will continue and Java players must use the private Chat option to authenticate."
            );
        }

        try {
            Optional<FloodgateFormProvider> optionalFloodgate =
                    new FloodgateFormProviderFactory().create(plugin);

            if (optionalFloodgate.isPresent()) {
                floodgateProvider = optionalFloodgate.get();
                providerRegistry.register(floodgateProvider);

                plugin.getLogger().info(
                        "Floodgate/Cumulus authentication forms enabled."
                );
            } else {
                plugin.getLogger().warning(
                        "Floodgate/Cumulus was not detected. Bedrock forms are unavailable; "
                                + "players can use private Chat authentication."
                );
            }
        } catch (LinkageError | RuntimeException exception) {
            floodgateProvider = null;
            plugin.getLogger().log(
                    Level.WARNING,
                    "Could not initialize the optional Floodgate/Cumulus provider. "
                            + "PSCore will continue with available authentication methods.",
                    exception
            );
        }

        new AuthFormProviderStartupCheck(
                plugin,
                providerRegistry
        ).report();
    }

    private void initializeLobby() {
        AuthLobbySettings settings = new AuthLobbySettings(plugin);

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
                worldManager,
                stateManager
        );

        returnLocationService = new AuthReturnLocationService(
                new SqlitePlayerLocationRepository(
                        plugin.getDatabaseManager()
                ),
                worldManager
        );
    }

    private void registerListeners() {
        PluginManager manager =
                plugin.getServer().getPluginManager();

        AuthLobbyProtectionRegistrar.register(
                plugin,
                worldManager,
                stateManager,
                timeoutManager,
                visibilityService,
                authService::isAuthenticated
        );

        chatInputListener = new AuthChatInputListener(plugin, formCoordinator);
        methodSelectionListener = new AuthMethodSelectionListener(
                plugin,
                authService,
                formCoordinator,
                chatInputListener,
                stateManager
        );

        manager.registerEvents(chatInputListener, plugin);
        manager.registerEvents(methodSelectionListener, plugin);
        manager.registerEvents(
                new AuthFormJoinListener(
                        plugin,
                        authService,
                        stateManager,
                        methodSelectionListener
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
                        methodSelectionListener
                ),
                plugin
        );

        manager.registerEvents(
                new AuthLocationListener(returnLocationService),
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
                requireCommand("doimatkhau");

        changePassword.setExecutor(
                new ChangePasswordCommand(authService)
        );

        PluginCommand resetAccount =
                requireCommand("resetacc");

        RoleDisplayService roles =
                plugin.requireFeature(RoleDisplayService.class);

        PlayerDataResetService playerDataResetService =
                new PlayerDataResetService(
                        plugin,
                        plugin.getDatabaseManager()
                );

        resetAccount.setExecutor(
                new ResetAccountCommand(
                        plugin,
                        authService,
                        playerDataResetService,
                        roles
                )
        );

        requireCommand("resetpass").setExecutor(
                new ResetPasswordCommand(
                        authService,
                        roles
                )
        );
    }

    private PluginCommand requireCommand(String name) {
        PluginCommand command = plugin.getCommand(name);

        if (command == null) {
            throw new IllegalStateException(
                    "Command '" + name + "' is missing from plugin.yml."
            );
        }

        return command;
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
        if (chatInputListener != null) {
            chatInputListener.clearAll();
            chatInputListener = null;
        }
        if (methodSelectionListener != null) {
            methodSelectionListener.clearAll();
            methodSelectionListener = null;
        }

        if (plugin != null) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                for (Player target : Bukkit.getOnlinePlayers()) {
                    if (viewer.equals(target)) {
                        continue;
                    }

                    if (GhostStateService.isHiddenGhost(target.getUniqueId())) {
                        viewer.hidePlayer(plugin, target);
                    } else {
                        viewer.showPlayer(plugin, target);
                    }
                }
            }
        }

        if (visibilityService != null) {
            visibilityService.clearWorldManager();
            visibilityService = null;
        }

        plugin = null;
    }
}
