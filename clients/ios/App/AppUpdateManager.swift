import Foundation
import SwiftUI

struct IOSUpdateRelease: Equatable {
    let version: String
    let tagName: String
    let releaseNotes: String
    let releaseURL: URL
}

enum IOSUpdateState: Equatable {
    case idle
    case checking
    case upToDate(Date)
    case available(IOSUpdateRelease, Date)
    case error(String, Date)
}

@MainActor
final class AppUpdateManager: ObservableObject {
    @Published private(set) var state: IOSUpdateState = .idle

    static let checkIntervalSeconds: TimeInterval = 2 * 60 * 60
    private var timer: Timer?

    var currentVersion: String {
        (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0.0"
    }

    var updateRepo: String {
        let configured = (Bundle.main.infoDictionary?["OryvexUpdateRepo"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return configured.isEmpty ? "TheMcping/OryvexDriveTunnel" : configured
    }

    func startAutoCheck() {
        guard timer == nil else { return }
        Task { await checkNow(manual: false) }
        timer = Timer.scheduledTimer(withTimeInterval: Self.checkIntervalSeconds, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in
                await self?.checkNow(manual: false)
            }
        }
    }

    func stopAutoCheck() {
        timer?.invalidate()
        timer = nil
    }

    func checkNow(manual: Bool) async {
        if case .checking = state { return }
        if manual { state = .checking }
        let now = Date()
        guard let url = URL(string: "https://api.github.com/repos/\(updateRepo)/releases/latest") else {
            if manual { state = .error("Invalid update repository URL.", now) }
            return
        }
        var request = URLRequest(url: url)
        request.timeoutInterval = 15
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("OryvexDriveTunnel-iOS/\(currentVersion)", forHTTPHeaderField: "User-Agent")

        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
                if manual { state = .error("Could not reach update server.", now) }
                return
            }
            guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let tagName = (json["tag_name"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
                  !tagName.isEmpty else {
                state = .upToDate(now)
                return
            }
            let latest = Self.normalize(tagName)
            if Self.compareVersions(latest, currentVersion) > 0 {
                let htmlURL = (json["html_url"] as? String).flatMap(URL.init(string:))
                    ?? URL(string: "https://github.com/\(updateRepo)/releases/latest")!
                let notes = (json["body"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                state = .available(IOSUpdateRelease(version: latest, tagName: tagName, releaseNotes: notes, releaseURL: htmlURL), now)
            } else {
                state = .upToDate(now)
            }
        } catch {
            if manual { state = .error(error.localizedDescription, now) }
        }
    }

    static func normalize(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "^[vV]", with: "", options: .regularExpression)
    }

    static func compareVersions(_ latest: String, _ current: String) -> Int {
        let a = numericParts(latest)
        let b = numericParts(current)
        let count = max(a.count, b.count)
        for i in 0..<count {
            let av = i < a.count ? a[i] : 0
            let bv = i < b.count ? b[i] : 0
            if av != bv { return av < bv ? -1 : 1 }
        }
        return normalize(latest).caseInsensitiveCompare(normalize(current)).rawValue
    }

    private static func numericParts(_ raw: String) -> [Int] {
        let core = normalize(raw).split(separator: "-").first.map(String.init) ?? ""
        return core.split(separator: ".").compactMap { Int($0) }
    }
}

struct AppUpdateCardView: View {
    @ObservedObject var updater: AppUpdateManager
    let palette: OryvexPalette

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image(systemName: "arrow.down.circle.fill")
                    .font(.title3)
                    .foregroundColor(palette.primary)
                VStack(alignment: .leading, spacing: 2) {
                    Text(titleText)
                        .font(.headline)
                        .foregroundColor(palette.textPrimary)
                    Text("Installed: v\(updater.currentVersion) · Auto-checks every 2 hours")
                        .font(.caption)
                        .foregroundColor(palette.textSecondary)
                }
                Spacer()
            }

            if case let .available(release, _) = updater.state {
                if !release.releaseNotes.isEmpty {
                    Text(String(release.releaseNotes.prefix(300)))
                        .font(.caption)
                        .foregroundColor(palette.textPrimary)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.cardElevated)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                Link(destination: release.releaseURL) {
                    Text("Get Update v\(release.version)")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(palette.primary)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            } else if case let .error(msg, _) = updater.state {
                Text(msg)
                    .font(.caption)
                    .foregroundColor(palette.danger)
            }

            Button {
                Task { await updater.checkNow(manual: true) }
            } label: {
                HStack(spacing: 6) {
                    if case .checking = updater.state {
                        ProgressView().scaleEffect(0.8)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                    Text("Check for updates")
                        .font(.subheadline.weight(.medium))
                }
                .foregroundColor(palette.textPrimary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background(palette.cardElevated)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            .buttonStyle(.plain)
        }
        .oryvexCard(palette)
    }

    private var titleText: String {
        switch updater.state {
        case .idle: return "App Updates"
        case .checking: return "Checking for updates…"
        case .upToDate: return "You're up to date"
        case let .available(rel, _): return "Update available: v\(rel.version)"
        case .error: return "Update check failed"
        }
    }
}
