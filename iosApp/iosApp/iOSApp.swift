import AVFoundation
import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        DispatchQueue.global(qos: .userInitiated).async {
            try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default)
            try? AVAudioSession.sharedInstance().setActive(true)
        }
        YtDlpBridge.shared.run = { args in
            HamstrPythonStart()
            var error: NSString?
            let list = (args as? [String]) ?? []
            let out = HamstrYtDlp(list, &error)
            return YtDlpResult(output: out ?? "", error: error as String?)
        }
        YtDlpBridge.shared.stop = { HamstrYtDlpStop() }
    }

    var body: some Scene {
        WindowGroup {
            ComposeView()
                .ignoresSafeArea()
                .onOpenURL { url in
                    MainViewControllerKt.stashUrl(url: url.absoluteString)
                }
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
