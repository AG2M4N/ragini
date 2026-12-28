import ExpoModulesCore
import Tailnet

// JS-facing wrapper around the Go core (../go/tailnet.go). Every function is
// async on the JS side and runs off the main thread here, because starting the
// node and talking to it can block briefly.
public class RaginiTailnetModule: Module {
  public func definition() -> ModuleDefinition {
    Name("RaginiTailnet")

    AsyncFunction("start") { (hostname: String) in
      let dir = try Self.stateDirectory()
      var error: NSError?
      TailnetStart(dir, hostname, &error)
      if let error { throw TailnetException(error.localizedDescription) }
    }

    AsyncFunction("state") { () -> String in
      TailnetState()
    }

    AsyncFunction("proxy") { (target: String) -> String in
      var error: NSError?
      let url = TailnetProxy(target, &error)
      if let error { throw TailnetException(error.localizedDescription) }
      return url
    }

    AsyncFunction("resume") { (target: String) -> String in
      TailnetResume(target)
    }

    AsyncFunction("logout") {
      var error: NSError?
      TailnetLogout(&error)
      if let error { throw TailnetException(error.localizedDescription) }
    }

    AsyncFunction("stop") {
      TailnetStop()
    }

    AsyncFunction("logs") { () -> String in
      TailnetLogs()
    }
  }

  // The node's identity lives here. Application Support persists across
  // launches and app updates; it is excluded from iCloud/iTunes backups so the
  // device key is never copied off the phone.
  private static func stateDirectory() throws -> String {
    let base = try FileManager.default.url(
      for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
    var dir = base.appendingPathComponent("tailnet", isDirectory: true)
    try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    var values = URLResourceValues()
    values.isExcludedFromBackup = true
    try? dir.setResourceValues(values)
    return dir.path
  }
}

internal final class TailnetException: GenericException<String> {
  override var reason: String { param }
}
