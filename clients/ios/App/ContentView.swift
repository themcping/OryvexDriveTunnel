import NetworkExtension
import SwiftUI
import UniformTypeIdentifiers

struct ContentView: View {
    private enum ProfileImportAction: Equatable { case add, replace }

    @StateObject private var tunnel = TunnelController()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var colorScheme
    @StateObject private var fileImport = ProfileFileImport()
    @StateObject private var updater = AppUpdateManager()
    @StateObject private var vpnLocation = VPNLocationManager()
    @State private var profileInput = ""
    @State private var profileName = ""
    @State private var showPasteInput = false
    @State private var profileImportAction: ProfileImportAction?
    @State private var showingRemoveConfirmation = false
    @State private var showingProfileFilePicker = false
    @State private var showingProfileScanner = false
    @State private var showingProfileShareChooser = false
    @State private var profileToShare: SharedProfile?
    @State private var showingVPNDisclosure = false
    @AppStorage("didAcceptVPNDataUseV1") private var didAcceptVPNDataUse = false
    @AppStorage("oryvexThemeMode") private var themeModeRaw: String = OryvexThemeMode.system.rawValue
    @AccessibilityFocusState private var statusFocused: Bool

    private var themeMode: OryvexThemeMode {
        OryvexThemeMode(rawValue: themeModeRaw) ?? .system
    }

    private var palette: OryvexPalette {
        OryvexPalette(isDark: colorScheme == .dark)
    }

    private var isConnected: Bool { tunnel.status == .connected }
    private var isConnecting: Bool {
        tunnel.isConnecting || tunnel.status == .connecting || tunnel.status == .reasserting
    }
    private var isRunning: Bool { isConnected || isConnecting }
    private var hasError: Bool { tunnel.connectionError != nil || tunnel.googleAuthorizationNeedsRenewal }

    var body: some View {
        NavigationStack {
            ZStack {
                palette.background.ignoresSafeArea()

                GeometryReader { proxy in
                    let isWide = proxy.size.width >= 700
                    ScrollView {
                        VStack(spacing: 16) {
                            if isWide {
                                HStack(alignment: .top, spacing: 20) {
                                    vpnHeroCard
                                        .frame(maxWidth: .infinity)
                                    VStack(spacing: 16) {
                                        profilesCard
                                        if tunnel.hasProfile {
                                            routeAndUsageCard
                                            driveActivityCard
                                        }
                                        if tunnel.hasProfile && profileImportAction == nil {
                                            alertsCard
                                        }
                                    }
                                    .frame(maxWidth: .infinity)
                                }
                            } else {
                                vpnHeroCard
                                profilesCard
                                if tunnel.hasProfile {
                                    routeAndUsageCard
                                    driveActivityCard
                                }
                                if tunnel.hasProfile && profileImportAction == nil {
                                    alertsCard
                                }
                            }

                            if tunnel.hasProfile && profileImportAction == nil, let message = tunnel.message {
                                HStack(spacing: 10) {
                                    Image(systemName: "exclamationmark.triangle.fill")
                                        .foregroundStyle(palette.danger)
                                    Text(message)
                                        .font(.subheadline)
                                        .foregroundStyle(palette.onDangerContainer)
                                }
                                .padding(14)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(palette.dangerContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            }

                            ConnectedLocationBadgeView(location: vpnLocation, palette: palette)

                            AppUpdateCardView(updater: updater, palette: palette)

                            Text("Oryvex DriveTunnel · Created by Muvixo")
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                                .padding(.top, 6)
                                .padding(.bottom, 16)
                        }
                        .padding(.horizontal, isWide ? 28 : 16)
                        .padding(.top, 12)
                        .frame(maxWidth: 1040)
                        .frame(maxWidth: .infinity)
                    }
                }
                // Import and the saved dashboard each start at the top of their own scroll view.
                .id(tunnel.hasProfile && profileImportAction == nil)

                // SweetAlert-style Animated Remove Confirmation Overlay (Smooth IN & OUT)
                if showingRemoveConfirmation {
                    Color.black.opacity(0.62)
                        .ignoresSafeArea()
                        .transition(.opacity)
                        .onTapGesture {
                            withAnimation(.easeInOut(duration: 0.18)) {
                                showingRemoveConfirmation = false
                            }
                        }

                    VStack(spacing: 14) {
                        ZStack {
                            Circle()
                                .fill(palette.dangerContainer)
                                .frame(width: 56, height: 56)
                            Image(systemName: "trash.fill")
                                .font(.title2)
                                .foregroundStyle(palette.danger)
                        }

                        Text("Remove saved profile?")
                            .font(.title3.bold())
                            .foregroundStyle(palette.textPrimary)
                            .multilineTextAlignment(.center)

                        Text("You will need client.oryvexdt to import this profile again.")
                            .font(.subheadline)
                            .foregroundStyle(palette.textSecondary)
                            .multilineTextAlignment(.center)

                        HStack(spacing: 10) {
                            Button {
                                withAnimation(.easeInOut(duration: 0.18)) {
                                    showingRemoveConfirmation = false
                                }
                            } label: {
                                Text("Cancel")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(palette.textPrimary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(palette.cardElevated)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }

                            Button {
                                withAnimation(.easeInOut(duration: 0.18)) {
                                    showingRemoveConfirmation = false
                                }
                                fileImport.cancel()
                                tunnel.removeProfile()
                                showPasteInput = false
                            } label: {
                                Text("Remove profile")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(palette.danger)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                        }
                        .padding(.top, 6)
                    }
                    .padding(22)
                    .frame(maxWidth: 340)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .stroke(palette.border, lineWidth: 1)
                    )
                    .padding(.horizontal, 24)
                    .transition(.opacity.combined(with: .scale(scale: 0.92)))
                }
            }
            .animation(.easeInOut(duration: 0.2), value: showingRemoveConfirmation)
            .navigationTitle("Oryvex DriveTunnel")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        themeModeRaw = themeMode.next().rawValue
                    } label: {
                        Image(systemName: themeMode.iconName)
                            .foregroundStyle(palette.textPrimary)
                    }
                    .accessibilityLabel("Theme: \(themeMode.label)")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink {
                        AboutOryvexDTView()
                    } label: {
                        Label("About OryvexDriveTunnel", systemImage: "info.circle")
                            .foregroundStyle(palette.textPrimary)
                    }
                }
            }
            .sheet(isPresented: $showingVPNDisclosure) {
                VPNDisclosureView {
                    didAcceptVPNDataUse = true
                    showingVPNDisclosure = false
                    Task { await tunnel.connect() }
                }
            }
            .sheet(isPresented: $showingProfileScanner) {
                ProfileQRScanner { profile in
                    showingProfileScanner = false
                    importProfile(profile)
                }
            }
            .sheet(item: $profileToShare) { profile in
                ProfileShareView(profile: profile)
            }
            .task { await tunnel.load() }
            .onDisappear {
                fileImport.cancel()
                tunnel.resetDriveActivity()
            }
            .onChange(of: profileInput) { _, _ in fileImport.cancel() }
            .onChange(of: profileImportAction) { _, _ in fileImport.cancel() }
            .task(id: tunnel.statusText) {
                guard tunnel.statusText == "Connecting…" else { return }
                // Fast transitions should announce their outcome, not a transient state.
                try? await Task.sleep(for: .seconds(1))
                guard !Task.isCancelled, tunnel.statusText == "Connecting…", !statusFocused else { return }
                AccessibilityNotification.Announcement("Connecting").post()
            }
            .task(id: tunnel.status == .connected && scenePhase == .active) {
                guard tunnel.status == .connected && scenePhase == .active else {
                    tunnel.resetDriveActivity()
                    return
                }
                while !Task.isCancelled {
                    await tunnel.refreshDriveActivity()
                    do {
                        try await Task.sleep(for: .seconds(10))
                    } catch {
                        break
                    }
                }
            }
            .onReceive(NotificationCenter.default.publisher(for: .NEVPNStatusDidChange)) { _ in
                tunnel.refreshStatus()
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { tunnel.refreshStatus() }
            }
            .onChange(of: tunnel.status) { previous, current in
                if current == .connected && previous != .connected && !statusFocused {
                    AccessibilityNotification.Announcement("VPN active").post()
                } else if current == .disconnected &&
                            (previous == .connected || previous == .connecting || previous == .reasserting || previous == .disconnecting) &&
                            tunnel.connectionError == nil && !tunnel.googleAuthorizationNeedsRenewal && !statusFocused {
                    AccessibilityNotification.Announcement("VPN disconnected").post()
                }
            }
            .onChange(of: tunnel.connectionError) { _, message in
                if let message {
                    AccessibilityNotification.Announcement(message).post()
                }
            }
            .onChange(of: tunnel.googleAuthorizationNeedsRenewal) { _, needsRenewal in
                if needsRenewal {
                    AccessibilityNotification.Announcement(
                        "Google access expired. Import a renewed profile to reconnect."
                    ).post()
                }
            }
            .fileImporter(isPresented: $showingProfileFilePicker, allowedContentTypes: [.item]) { result in
                guard let replacing = fileImport.finishPicker(currentReplacing: profileImportAction == .replace) else { return }
                switch result {
                case .success(let url):
                    tunnel.message = nil
                    fileImport.start(at: url) { result in
                        switch result {
                        case .success(let value):
                            importProfile(value, replacing: replacing)
                        case .failure(let error as ProfileFileError):
                            tunnel.message = error.localizedDescription
                        case .failure:
                            tunnel.message = ProfileFileError.unreadable.localizedDescription
                        }
                    }
                case .failure(let error):
                    fileImport.cancel()
                    let fileError = error as NSError
                    if fileError.domain != NSCocoaErrorDomain || fileError.code != NSUserCancelledError {
                        tunnel.message = ProfileFileError.unreadable.localizedDescription
                    }
                }
            }
        }
        .tint(palette.primary)
    }

    // MARK: - VPN Power Hero Card (matches Android & Desktop)

    private var powerRingColor: Color {
        if hasError { return palette.dangerContainer }
        if isConnected { return palette.connectedContainer }
        if isConnecting { return palette.warningContainer }
        return palette.primaryContainer
    }

    private var powerCoreColor: Color {
        if hasError { return palette.danger }
        if isConnected { return palette.connected }
        if isConnecting { return palette.warning }
        return palette.primary
    }

    private var heroBorderColor: Color {
        if hasError { return palette.danger }
        if isConnected { return palette.connected }
        if isConnecting { return palette.warning }
        return palette.border
    }

    private var vpnHeroCard: some View {
        VStack(spacing: 16) {
            // Live Status Pill
            HStack(spacing: 6) {
                Circle()
                    .fill(powerCoreColor)
                    .frame(width: 8, height: 8)
                Text(isConnected ? "PROTECTED" : (isConnecting ? "CONNECTING" : (hasError ? "ATTENTION" : "DISCONNECTED")))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(
                        hasError ? palette.onDangerContainer :
                        (isConnected ? palette.onConnectedContainer :
                         (isConnecting ? palette.onWarningContainer : palette.onPrimaryContainer))
                    )
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 5)
            .background(powerRingColor)
            .clipShape(Capsule())

            // Tactile Circular VPN Power Ring Button
            Button {
                triggerPrimaryVpnAction()
            } label: {
                ZStack {
                    Circle()
                        .fill(powerRingColor)
                        .frame(width: 136, height: 136)
                    Circle()
                        .fill(powerCoreColor)
                        .frame(width: 104, height: 104)
                        .overlay(
                            Circle()
                                .stroke(Color.white.opacity(0.22), lineWidth: 2)
                        )
                    VStack(spacing: 4) {
                        if isConnecting {
                            ProgressView()
                                .tint(.white)
                                .scaleEffect(1.1)
                        } else {
                            Image(systemName: isConnected ? "checkmark.shield.fill" : "power")
                                .font(.system(size: 32, weight: .semibold))
                                .foregroundStyle(.white)
                        }
                        Text(isConnected ? "STOP" : (isConnecting ? "CANCEL" : (tunnel.hasProfile ? "CONNECT" : "SETUP")))
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white)
                    }
                }
            }
            .buttonStyle(.plain)
            .disabled(tunnel.hasProfile && !isRunning && (!tunnel.canConnect || profileImportAction != nil))
            .animation(.easeInOut(duration: 0.24), value: tunnel.status)

            VStack(spacing: 6) {
                Text(statusTitle)
                    .font(.title2.bold())
                    .foregroundStyle(palette.textPrimary)
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                    .accessibilityFocused($statusFocused)

                if let detail = statusDetail {
                    Text(detail)
                        .font(.subheadline)
                        .foregroundStyle(palette.textSecondary)
                        .multilineTextAlignment(.center)
                }

                if tunnel.hasProfile {
                    Text("Google access: \(tunnel.routeTitle)")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(palette.textSecondary)
                }
            }

            // Primary Action Buttons
            VStack(spacing: 10) {
                if tunnel.isConnecting {
                    Button(role: .cancel) {
                        tunnel.disconnect()
                    } label: {
                        Label("Cancel connection", systemImage: "xmark.circle")
                            .font(.headline)
                            .foregroundStyle(palette.danger)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(palette.dangerContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                } else if isRunning {
                    Button(role: .destructive) {
                        tunnel.disconnect()
                    } label: {
                        Label("Disconnect", systemImage: "power")
                            .font(.headline)
                            .foregroundStyle(palette.danger)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .background(palette.dangerContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    if isConnected {
                        Button {
                            Task { await tunnel.testExit() }
                        } label: {
                            Label(tunnel.isTestingExit ? "Testing exit…" : "Test exit", systemImage: "network")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.primary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(palette.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .disabled(tunnel.isTestingExit)
                    }
                } else if tunnel.hasProfile {
                    if tunnel.googleAuthorizationNeedsRenewal {
                        Button {
                            beginProfileImport(.replace)
                        } label: {
                            Label("Import renewed profile", systemImage: "arrow.triangle.2.circlepath")
                                .font(.headline)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .background(palette.primary)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .disabled(!tunnel.canConnect || profileImportAction != nil)
                    } else {
                        Button {
                            if didAcceptVPNDataUse {
                                Task { await tunnel.connect() }
                            } else {
                                showingVPNDisclosure = true
                            }
                        } label: {
                            Label("Connect", systemImage: "power")
                                .font(.headline)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 14)
                                .background(palette.primary)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .disabled(!tunnel.canConnect || profileImportAction != nil)
                    }
                }

                if let message = tunnel.connectionError {
                    HStack(spacing: 8) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(palette.danger)
                        Text(message)
                            .font(.footnote)
                            .foregroundStyle(palette.onDangerContainer)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(12)
                    .background(palette.dangerContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
        }
        .frame(maxWidth: .infinity)
        .oryvexCard(palette, border: heroBorderColor)
    }

    // MARK: - Profiles Card

    private var profilesCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(profileSectionTitle)
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primary)
                .textCase(.uppercase)

            if let selected = tunnel.selectedProfile, profileImportAction == nil {
                if tunnel.profiles.count > 1 {
                    HStack {
                        Text("Active profile")
                            .font(.subheadline)
                            .foregroundStyle(palette.textSecondary)
                        Spacer()
                        Picker("Active profile", selection: Binding(
                            get: { tunnel.selectedProfile?.id ?? selected.id },
                            set: { tunnel.selectProfile($0) }
                        )) {
                            ForEach(tunnel.profiles) { profile in
                                Text(profile.name).tag(profile.id)
                            }
                        }
                        .pickerStyle(.menu)
                        .accessibilityIdentifier("active-profile")
                        .disabled(!tunnel.canChangeRoute)
                    }
                } else {
                    LabeledContent("Active profile", value: selected.name)
                        .foregroundStyle(palette.textPrimary)
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel("Active profile")
                        .accessibilityValue(selected.name)
                        .accessibilityIdentifier("active-profile-summary")
                }

                Label("Profile stored on this iPhone", systemImage: "key.fill")
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)

                Divider().overlay(palette.border)

                VStack(spacing: 8) {
                    HStack(spacing: 8) {
                        Button {
                            if tunnel.profiles.count > 1 {
                                showingProfileShareChooser = true
                            } else {
                                shareProfile(selected.id)
                            }
                        } label: {
                            Label("Share profile", systemImage: "square.and.arrow.up")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.textPrimary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(palette.cardElevated)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .confirmationDialog("Choose a profile to share", isPresented: $showingProfileShareChooser, titleVisibility: .visible) {
                            ForEach(tunnel.profiles) { profile in
                                Button(profile.name) { shareProfile(profile.id) }
                            }
                        }

                        Button {
                            beginProfileImport(.add)
                        } label: {
                            Label("Add profile", systemImage: "plus")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.primary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(palette.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .disabled(!tunnel.canChangeRoute)
                    }

                    HStack(spacing: 8) {
                        if !tunnel.googleAuthorizationNeedsRenewal {
                            Button {
                                beginProfileImport(.replace)
                            } label: {
                                Text("Replace profile")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(palette.textPrimary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 10)
                                    .background(palette.cardElevated)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .disabled(!tunnel.canChangeRoute)
                        }

                        Button(role: .destructive) {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                showingRemoveConfirmation = true
                            }
                        } label: {
                            Text("Remove profile")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(palette.danger)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(palette.dangerContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .disabled(!tunnel.canChangeRoute)
                    }
                }
            } else {
                if profileImportAction != .replace {
                    TextField("Profile name (optional)", text: $profileName)
                        .autocorrectionDisabled()
                        .padding(12)
                        .background(palette.cardElevated)
                        .foregroundStyle(palette.textPrimary)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .disabled(fileImport.isReading || !tunnel.canChangeRoute)
                }

                HStack(spacing: 8) {
                    PasteButton(payloadType: String.self) { profiles in
                        guard let profile = profiles.first, !fileImport.isReading else { return }
                        importProfile(profile)
                    }
                    .accessibilityLabel("Paste profile")
                    .accessibilityIdentifier("paste-profile")
                    .disabled(fileImport.isReading || !tunnel.canChangeRoute)

                    Button {
                        showingProfileScanner = true
                    } label: {
                        Label("Scan QR code", systemImage: "qrcode.viewfinder")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(palette.cardElevated)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .disabled(fileImport.isReading || !tunnel.canChangeRoute)
                }

                Button {
                    if fileImport.beginPicker(replacing: profileImportAction == .replace) {
                        showingProfileFilePicker = true
                    }
                } label: {
                    Label("Choose client.oryvexdt file", systemImage: "doc")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(palette.primary)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .disabled(fileImport.isReading || !tunnel.canChangeRoute)

                if fileImport.isReading {
                    HStack {
                        ProgressView("Reading profile…")
                        Spacer()
                        Button("Cancel file import", role: .cancel) { fileImport.cancel() }
                    }
                }

                DisclosureGroup("Enter profile manually", isExpanded: $showPasteInput) {
                    VStack(spacing: 10) {
                        SecureField("OryvexDriveTunnel profile or client.json", text: $profileInput)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .privacySensitive()
                            .padding(12)
                            .background(palette.cardElevated)
                            .foregroundStyle(palette.textPrimary)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                        Button {
                            importProfile(profileInput)
                        } label: {
                            Text(profileImportAction == .replace ? "Import updated profile" : "Import pasted profile")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 11)
                                .background(palette.primary)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .disabled(fileImport.isReading || !tunnel.canChangeRoute || profileInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                    .padding(.top, 8)
                }
                .tint(palette.primary)
                .foregroundStyle(palette.textPrimary)

                if let message = tunnel.message {
                    Label(message, systemImage: "exclamationmark.triangle.fill")
                        .font(.footnote)
                        .foregroundStyle(palette.danger)
                }

                if profileImportAction != nil {
                    Button("Cancel") {
                        resetProfileImport()
                        tunnel.message = nil
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.textSecondary)
                }

                if !tunnel.hasProfile {
                    Text("Use the profile from your OryvexDriveTunnel exit. iOS stores it in this device's Keychain.")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                }
            }
        }
        .oryvexCard(palette)
    }

    // MARK: - Route & Drive Usage Card

    private var routeAndUsageCard: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Connection Settings")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primary)
                .textCase(.uppercase)

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Google access route")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(palette.textPrimary)
                    Spacer()
                    Picker("Route", selection: Binding(
                        get: { tunnel.routeMode },
                        set: { tunnel.selectRoute($0) }
                    )) {
                        ForEach(tunnel.routeChoices) { mode in
                            Text(mode == .profile ? tunnel.routeTitle : mode.title).tag(mode)
                        }
                    }
                    .pickerStyle(.menu)
                    .disabled(!tunnel.canChangeRoute || profileImportAction != nil)
                }
                Text(tunnel.routeDetail)
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)
            }

            Divider().overlay(palette.border)

            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("Drive usage")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(palette.textPrimary)
                    Spacer()
                    Picker("Drive usage", selection: Binding(
                        get: { tunnel.lowerDriveUsage },
                        set: { tunnel.selectLowerDriveUsage($0) }
                    )) {
                        Text("Profile default").tag(false)
                        Text("Lower Drive usage").tag(true)
                    }
                    .pickerStyle(.menu)
                    .accessibilityIdentifier("drive-usage")
                }
                Text("Lower Drive usage checks for TCP responses less often, which can slow page loads. Changes apply on the next connection.")
                    .font(.footnote)
                    .foregroundStyle(palette.textSecondary)
            }
        }
        .oryvexCard(palette)
    }

    // MARK: - Drive Activity Card

    private var driveActivityCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Client Drive Activity")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primary)
                .textCase(.uppercase)

            switch tunnel.driveActivityState {
            case .unavailable:
                Text(tunnel.status == .connected
                     ? "Client activity unavailable. OryvexDriveTunnel will try again."
                     : "Client activity unavailable while disconnected.")
                    .font(.subheadline)
                    .foregroundStyle(palette.textSecondary)
            case .measuring:
                Text("Measuring this iPhone's Drive activity…")
                    .font(.subheadline)
                    .foregroundStyle(palette.textSecondary)
            case .live(let units, let errors, _):
                LabeledContent("Recent quota pace", value: "~\(units.formatted()) units/min")
                    .foregroundStyle(palette.textPrimary)
                LabeledContent("Request errors", value: "~\(errors.formatted())/min")
                    .foregroundStyle(palette.textPrimary)
            }

            if let cooldown = tunnel.driveActivityState.cooldownDescription {
                Label("Drive cooldown: \(cooldown) remaining", systemImage: "pause.circle.fill")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.warning)
            }

            Text("Client only. The exit and other apps can also use the Google project quota.")
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
        }
        .oryvexCard(palette)
    }

    // MARK: - Stop Alert Settings Card

    private var alertsCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            TunnelStopAlertSettingsView()
        }
        .oryvexCard(palette)
    }

    // MARK: - Helpers

    private var profileSectionTitle: String {
        switch profileImportAction {
        case .add: return "Add profile"
        case .replace: return "Replace profile"
        case nil: return tunnel.hasProfile ? "Profiles" : "Profile"
        }
    }

    private func triggerPrimaryVpnAction() {
        if isRunning {
            tunnel.disconnect()
        } else if tunnel.hasProfile {
            if tunnel.googleAuthorizationNeedsRenewal {
                beginProfileImport(.replace)
            } else if didAcceptVPNDataUse {
                Task { await tunnel.connect() }
            } else {
                showingVPNDisclosure = true
            }
        } else {
            beginProfileImport(.add)
        }
    }

    private func importProfile(_ value: String, replacing: Bool? = nil) {
        fileImport.cancel()
        tunnel.importProfile(value, name: profileName, replacing: replacing ?? (profileImportAction == .replace))
        if tunnel.message == nil {
            resetProfileImport()
        }
    }

    private func shareProfile(_ id: UUID) {
        do {
            guard let profile = try ProfileVault.profile(id: id) else {
                throw VaultError.missingProfile
            }
            profileToShare = try SharedProfile(profile)
            tunnel.message = nil
        } catch {
            tunnel.message = error.localizedDescription
        }
    }

    private func beginProfileImport(_ action: ProfileImportAction) {
        resetProfileImport()
        profileImportAction = action
        tunnel.message = nil
    }

    private func resetProfileImport() {
        fileImport.cancel()
        profileInput = ""
        profileName = ""
        showPasteInput = false
        profileImportAction = nil
    }

    private var statusTitle: String {
        if tunnel.googleAuthorizationNeedsRenewal { return "Google access expired" }
        return tunnel.hasProfile ? tunnel.statusText : "Set up Oryvex DriveTunnel"
    }

    private var statusDetail: String? {
        if tunnel.googleAuthorizationNeedsRenewal { return "Ask your exit owner for a renewed profile." }
        if tunnel.status == .connected { return tunnel.exitProbeMessage }
        return tunnel.hasProfile ? "Google Drive transport" : "Import a profile to connect"
    }
}
