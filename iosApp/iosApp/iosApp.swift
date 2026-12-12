import SwiftUI
import SharedUI
import FoundationModels

@main
struct ComposeApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView().ignoresSafeArea(.all)
        }
    }
}

struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        return MainKt.MainViewController(authoring: AppleFoundationModelsAdapter())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // Updates will be handled by Compose
    }
}

final class AppleFoundationModelsAdapter: NSObject, LocalAuthoringAdapter {
    private let lock = NSLock()
    private var tasks: [Int64: Task<Void, Never>] = [:]

    func availability() -> String {
        guard #available(iOS 26.0, *) else { return "unavailable: requires iOS 26" }
        switch SystemLanguageModel.default.availability {
        case .available: return "available"
        case .unavailable(let reason): return "unavailable: \(reason)"
        @unknown default: return "unavailable: unknown model state"
        }
    }

    func generate(requestId: Int64, prompt: String, completion: @escaping (String) -> Void) {
        guard #available(iOS 26.0, *), case .available = SystemLanguageModel.default.availability else {
            completion(Self.encode(["requestId": requestId, "error": availability()]))
            return
        }
        lock.lock()
        let task = Task {
            do {
                let session = LanguageModelSession(instructions: "Return only compact JSON matching the requested proposal contract. Never include markdown.")
                let response = try await session.respond(to: prompt)
                guard !Task.isCancelled else {
                    removeTask(requestId)
                    return
                }
                completion(Self.encode(["requestId": requestId, "result": response.content]))
            } catch {
                guard !Task.isCancelled else {
                    removeTask(requestId)
                    return
                }
                completion(Self.encode(["requestId": requestId, "error": String(describing: error)]))
            }
            removeTask(requestId)
        }
        tasks[requestId] = task
        lock.unlock()
    }

    func cancel(requestId: Int64) {
        lock.lock()
        let task = tasks.removeValue(forKey: requestId)
        lock.unlock()
        task?.cancel()
    }

    private func removeTask(_ requestId: Int64) {
        lock.lock()
        tasks.removeValue(forKey: requestId)
        lock.unlock()
    }

    private static func encode(_ value: [String: Any]) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: value), let text = String(data: data, encoding: .utf8) else {
            return "{\"error\":\"Could not encode local model response\"}"
        }
        return text
    }
}
