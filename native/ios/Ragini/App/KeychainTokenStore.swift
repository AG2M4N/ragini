import Foundation
import Security

/// The session in the iOS keychain: readable after the first unlock, never
/// copied to another device or a backup.
final class KeychainTokenStore: TokenStore, @unchecked Sendable {
    private static let service = "in.ragini.mobile.session"
    private enum Item: String, CaseIterable {
        case accessToken = "access_token"
        case refreshToken = "refresh_token"
        case user
    }

    private let lock = NSLock()
    private var cached: AuthState?

    var state: AuthState {
        lock.withLock { current() }
    }

    func update(_ change: (inout AuthState) -> Void) {
        lock.withLock {
            let old = current()
            var new = old
            change(&new)
            guard new != old else { return }
            cached = new
            if new.accessToken != old.accessToken { write(.accessToken, new.accessToken.map { Data($0.utf8) }) }
            if new.refreshToken != old.refreshToken { write(.refreshToken, new.refreshToken.map { Data($0.utf8) }) }
            if new.user != old.user { write(.user, new.user.flatMap { try? JSONEncoder().encode($0) }) }
        }
    }

    // Call with the lock held.
    private func current() -> AuthState {
        if let cached { return cached }
        let state = AuthState(
            accessToken: read(.accessToken).map { String(decoding: $0, as: UTF8.self) },
            refreshToken: read(.refreshToken).map { String(decoding: $0, as: UTF8.self) },
            user: read(.user).flatMap { try? JSONDecoder().decode(User.self, from: $0) })
        cached = state
        return state
    }

    private func query(_ item: Item) -> [CFString: Any] {
        [kSecClass: kSecClassGenericPassword,
         kSecAttrService: Self.service,
         kSecAttrAccount: item.rawValue]
    }

    private func read(_ item: Item) -> Data? {
        var q = query(item)
        q[kSecReturnData] = true
        q[kSecMatchLimit] = kSecMatchLimitOne
        var out: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess else { return nil }
        return out as? Data
    }

    private func write(_ item: Item, _ value: Data?) {
        guard let value else {
            SecItemDelete(query(item) as CFDictionary)
            return
        }
        let attributes: [CFString: Any] = [
            kSecValueData: value,
            kSecAttrAccessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        ]
        let status = SecItemUpdate(query(item) as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            SecItemAdd(query(item).merging(attributes) { $1 } as CFDictionary, nil)
        }
    }
}
