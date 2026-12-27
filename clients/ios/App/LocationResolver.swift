import Foundation
import SwiftUI
import UIKit

struct IOSVpnLocationInfo: Equatable {
    let countryCode: String
    let countryName: String
    let city: String
    let ip: String
}

enum IOSLocationState: Equatable {
    case hidden
    case finding
    case found(IOSVpnLocationInfo)
    case unavailable
}

@MainActor
final class VPNLocationManager: ObservableObject {
    @Published private(set) var state: IOSLocationState = .hidden
    private var lookupTask: Task<Void, Never>?
    private var cachedCountries: [String: String]?

    private struct Mirror {
        let url: String
        let isTrace: Bool
    }

    private let mirrors: [Mirror] = [
        Mirror(url: "https://ipwho.is/", isTrace: false),
        Mirror(url: "https://api.country.is/", isTrace: false),
        Mirror(url: "https://get.geojs.io/v1/ip/geo.json", isTrace: false),
        Mirror(url: "https://ipapi.co/json/", isTrace: false),
        Mirror(url: "https://ipinfo.io/json", isTrace: false),
        Mirror(url: "https://api.ip.sb/geoip", isTrace: false),
        Mirror(url: "https://ipapi.is/", isTrace: false),
        Mirror(url: "https://freeipapi.com/api/json", isTrace: false),
        Mirror(url: "https://reallyfreegeoip.org/json/", isTrace: false),
        Mirror(url: "https://1.1.1.1/cdn-cgi/trace", isTrace: true),
        Mirror(url: "https://www.cloudflare.com/cdn-cgi/trace", isTrace: true),
    ]

    func reset() {
        lookupTask?.cancel()
        lookupTask = nil
        withAnimation(.spring(response: 0.35, dampingFraction: 0.82)) {
            state = .hidden
        }
    }

    func refresh() {
        lookupTask?.cancel()
        withAnimation(.spring(response: 0.35, dampingFraction: 0.82)) {
            state = .finding
        }
        lookupTask = Task {
            try? await Task.sleep(nanoseconds: 650_000_000)
            guard !Task.isCancelled else { return }
            let found = await detectFromMirrors()
            guard !Task.isCancelled else { return }
            withAnimation(.spring(response: 0.42, dampingFraction: 0.78)) {
                state = found.map(IOSLocationState.found) ?? .unavailable
            }
        }
    }

    func loadFlagImage(countryCode: String) -> UIImage? {
        let cc = countryCode.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard cc.count == 2 else { return nil }
        if let url = Bundle.main.url(forResource: cc, withExtension: "png", subdirectory: "flags") {
            return UIImage(contentsOfFile: url.path)
        }
        return nil
    }

    private func resolveCountryName(code: String, fallback: String) -> String {
        let cc = code.uppercased()
        if cachedCountries == nil,
           let url = Bundle.main.url(forResource: "countries", withExtension: "json", subdirectory: "flags"),
           let data = try? Data(contentsOf: url),
           let map = try? JSONSerialization.jsonObject(with: data) as? [String: String] {
            cachedCountries = map
        }
        if let name = cachedCountries?[cc], !name.isEmpty { return name }
        if let localized = Locale(identifier: "en_US").localizedString(forRegionCode: cc), !localized.isEmpty {
            return localized
        }
        return fallback.isEmpty ? cc : fallback
    }

    private func detectFromMirrors() async -> IOSVpnLocationInfo? {
        for mirror in mirrors {
            guard !Task.isCancelled else { return nil }
            if let info = await fetch(mirror: mirror) {
                return info
            }
        }
        return nil
    }

    private func fetch(mirror: Mirror) async -> IOSVpnLocationInfo? {
        guard let url = URL(string: mirror.url) else { return nil }
        var req = URLRequest(url: url)
        req.timeoutInterval = 6
        req.setValue(mirror.isTrace ? "text/plain" : "application/json", forHTTPHeaderField: "Accept")
        req.setValue("OryvexDriveTunnel-iOS", forHTTPHeaderField: "User-Agent")

        let cfg = URLSessionConfiguration.ephemeral
        cfg.requestCachePolicy = .reloadIgnoringLocalAndRemoteCacheData
        cfg.urlCache = nil
        cfg.timeoutIntervalForRequest = 6
        let session = URLSession(configuration: cfg)
        defer { session.invalidateAndCancel() }

        guard let (data, resp) = try? await session.data(for: req),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode) else {
            return nil
        }

        if mirror.isTrace {
            guard let text = String(data: data, encoding: .utf8) else { return nil }
            var loc = ""
            var ip = ""
            for line in text.split(separator: "\n") {
                let parts = line.split(separator: "=", maxSplits: 1)
                if parts.count == 2 {
                    if parts[0] == "loc" { loc = String(parts[1]).trimmingCharacters(in: .whitespacesAndNewlines) }
                    if parts[0] == "ip" { ip = String(parts[1]).trimmingCharacters(in: .whitespacesAndNewlines) }
                }
            }
            guard loc.count == 2, loc.uppercased() != "XX" else { return nil }
            return IOSVpnLocationInfo(
                countryCode: loc.uppercased(),
                countryName: resolveCountryName(code: loc, fallback: ""),
                city: "",
                ip: ip
            )
        }

        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if let success = json["success"] as? Bool, !success { return nil }
        if let err = json["error"] as? Bool, err { return nil }

        let nested = json["location"] as? [String: Any]
        let candidates = [
            json["country_code"] as? String,
            json["countryCode"] as? String,
            nested?["country_code"] as? String,
            (json["country"] as? String).flatMap { $0.count == 2 ? $0 : nil },
        ]
        guard let rawCode = candidates.compactMap({ $0?.trimmingCharacters(in: .whitespacesAndNewlines) }).first(where: { $0.count == 2 })?.uppercased(),
              rawCode != "XX", rawCode != "T1" else {
            return nil
        }

        let rawName = [
            json["country_name"] as? String,
            json["countryName"] as? String,
            nested?["country"] as? String,
            (json["country"] as? String).flatMap { $0.count > 2 ? $0 : nil },
        ].compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }.first(where: { !$0.isEmpty }) ?? ""

        let city = [
            json["city"] as? String,
            json["cityName"] as? String,
            nested?["city"] as? String,
        ].compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }.first(where: { !$0.isEmpty }) ?? ""

        let ip = [
            json["ip"] as? String,
            json["ipAddress"] as? String,
            json["query"] as? String,
        ].compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }.first(where: { !$0.isEmpty }) ?? ""

        return IOSVpnLocationInfo(
            countryCode: rawCode,
            countryName: resolveCountryName(code: rawCode, fallback: rawName),
            city: city,
            ip: ip
        )
    }
}

struct ConnectedLocationBadgeView: View {
    @ObservedObject var location: VPNLocationManager
    let palette: OryvexPalette

    var body: some View {
        Group {
            switch location.state {
            case .hidden:
                EmptyView()
            case .finding:
                HStack(spacing: 10) {
                    ProgressView()
                        .tint(palette.primary)
                        .scaleEffect(0.85)
                    Text("Finding your location…")
                        .font(.subheadline.weight(.medium))
                        .foregroundColor(palette.textPrimary)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(palette.cardElevated)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(palette.border, lineWidth: 1))
                .transition(.opacity.combined(with: .scale(scale: 0.95)))
            case let .found(info):
                Button {
                    location.refresh()
                } label: {
                    HStack(spacing: 12) {
                        if let img = location.loadFlagImage(countryCode: info.countryCode) {
                            Image(uiImage: img)
                                .resizable()
                                .aspectRatio(contentMode: .fill)
                                .frame(width: 36, height: 26)
                                .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 5, style: .continuous).stroke(palette.border, lineWidth: 1))
                        } else {
                            Image(systemName: "globe")
                                .font(.title3)
                                .foregroundColor(palette.connected)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(info.countryName)
                                .font(.subheadline.weight(.semibold))
                                .foregroundColor(palette.textPrimary)
                                .lineLimit(1)
                            let subtitle = [info.city, info.ip].filter { !$0.isEmpty }.joined(separator: " · ")
                            Text(subtitle.isEmpty ? "Connected (\(info.countryCode))" : subtitle)
                                .font(.caption)
                                .foregroundColor(palette.textSecondary)
                                .lineLimit(1)
                        }
                        Image(systemName: "arrow.clockwise")
                            .font(.caption)
                            .foregroundColor(palette.textSecondary)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(palette.cardElevated)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(palette.connected.opacity(0.45), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .transition(.opacity.combined(with: .scale(scale: 0.95)))
            case .unavailable:
                Button {
                    location.refresh()
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "globe")
                            .foregroundColor(palette.textSecondary)
                        Text("Location unavailable · Tap to retry")
                            .font(.caption)
                            .foregroundColor(palette.textSecondary)
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(palette.cardElevated)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .transition(.opacity)
            }
        }
    }
}
