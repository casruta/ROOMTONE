import Foundation
import Security

/// The name and room are ordinary settings. The password goes in the Keychain,
/// on this phone only.
extension SavedRoom {
    private static let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: "Roomtone room password"
    ]

    static func load() -> SavedRoom {
        let settings = UserDefaults.standard
        var saved = SavedRoom()
        saved.name = settings.string(forKey: "name") ?? ""
        saved.room = settings.string(forKey: "room") ?? ""
        saved.hosting = settings.object(forKey: "hosting") as? Bool ?? true
        var result: CFTypeRef?
        var search = query
        search[kSecReturnData as String] = true
        if SecItemCopyMatching(search as CFDictionary, &result) == errSecSuccess, let data = result as? Data {
            saved.password = String(data: data, encoding: .utf8) ?? ""
        }
        return saved
    }

    func save() {
        let settings = UserDefaults.standard
        settings.set(name, forKey: "name")
        settings.set(room, forKey: "room")
        settings.set(hosting, forKey: "hosting")
        SecItemDelete(Self.query as CFDictionary)
        guard !password.isEmpty else { return }
        var item = Self.query
        item[kSecValueData as String] = Data(password.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }
}
