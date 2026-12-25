import Foundation
import Security
let args = CommandLine.arguments
if args.count != 3 { exit(2) }
let action = args[1], account = args[2]
if !["paired-eye-v1", "synthetic-check-v1"].contains(account) { exit(2) }
let key: [String:Any] = [kSecClass as String:kSecClassGenericPassword, kSecAttrService as String:"com.example.leeos.discussion-shortcut",kSecAttrAccount as String:account]
if action == "get" {
 var query = key; query[kSecReturnData as String] = true; query[kSecMatchLimit as String] = kSecMatchLimitOne
 var result: CFTypeRef?; let status = SecItemCopyMatching(query as CFDictionary, &result)
 if status == errSecItemNotFound { exit(3) }
 guard status == errSecSuccess, let data = result as? Data else { exit(4) }
 FileHandle.standardOutput.write(data)
} else if action == "put" {
 let data = FileHandle.standardInput.readDataToEndOfFile(); guard data.count > 0 && data.count <= 4096 else { exit(2) }
 let update = SecItemUpdate(key as CFDictionary, [kSecValueData as String:data] as CFDictionary)
 if update == errSecItemNotFound { var item=key; item[kSecValueData as String]=data; guard SecItemAdd(item as CFDictionary,nil)==errSecSuccess else { exit(4) } }
 else if update != errSecSuccess { exit(4) }
} else if action == "delete" {
 let status = SecItemDelete(key as CFDictionary); if status != errSecSuccess && status != errSecItemNotFound { exit(4) }
} else { exit(2) }
