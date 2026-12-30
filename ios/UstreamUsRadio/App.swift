import UIKit
import WebKit
import AVFoundation
import MediaPlayer

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = ListenerController()
        window.makeKeyAndVisible()
        self.window = window
        return true
    }
}

final class ListenerController: UIViewController, WKNavigationDelegate, WKScriptMessageHandler {
    let radio = LiveRadio()
    private var web: WKWebView!
    let home = URL(string: "https://ustreamusradio.live/listen-app/")!
    private var ticker: Timer?
    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 21/255, green: 22/255, blue: 25/255, alpha: 1)
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = .all
        config.userContentController.add(self, name: "usrRadio")
        if let path = Bundle.main.url(forResource: "bridge", withExtension: "js"), let script = try? String(contentsOf: path, encoding: .utf8) {
            config.userContentController.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentEnd, forMainFrameOnly: true))
        }
        web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = self
        web.translatesAutoresizingMaskIntoConstraints = false
        web.isOpaque = false
        web.backgroundColor = view.backgroundColor
        view.addSubview(web)
        NSLayoutConstraint.activate([web.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), web.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor), web.leadingAnchor.constraint(equalTo: view.leadingAnchor), web.trailingAnchor.constraint(equalTo: view.trailingAnchor)])
        web.load(URLRequest(url: home))
        radio.changed = { [weak self] in self?.sync() }
        ticker = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.sync() }
    }
    deinit { ticker?.invalidate(); web?.configuration.userContentController.removeScriptMessageHandler(forName: "usrRadio") }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    func trusted(_ url: URL?) -> Bool {
        guard let url = url else { return false }
        return url.scheme == "https" && url.host?.lowercased() == "ustreamusradio.live" && url.port == nil && url.path.hasPrefix("/listen-app")
    }
    func sync() {
        guard let web = web, trusted(web.url) else { return }
        web.evaluateJavaScript("window.__usrNativeState&&window.__usrNativeState('\(radio.state)')", completionHandler: nil)
    }
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == "usrRadio", message.frameInfo.isMainFrame, trusted(message.frameInfo.request.url), trusted(web.url), (message.body as? String) == "toggle" else { return }
        radio.toggle()
    }
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { sync() }
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else { decisionHandler(.cancel); return }
        if navigationAction.targetFrame?.isMainFrame == false { decisionHandler(.allow); return }
        if trusted(url) { decisionHandler(.allow); return }
        if url.scheme == "https" || url.scheme == "mailto" { UIApplication.shared.open(url) }
        decisionHandler(.cancel)
    }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        let a = UIAlertController(title: "Unable to connect", message: "Check your internet connection and try again.", preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "Retry", style: .default) { [weak self] _ in guard let self else {return}; self.web.load(URLRequest(url:self.home)) })
        a.addAction(UIAlertAction(title: "Cancel", style: .cancel))
        if presentedViewController == nil { present(a, animated: true) }
    }
}

final class LiveRadio {
    var state = "idle" { didSet { changed?() } }
    var changed: (() -> Void)?
    private var player: AVPlayer?
    private var observation: NSKeyValueObservation?
    private var itemObservation: NSKeyValueObservation?
    private var timeout: Timer?
    private var metaTimer: Timer?
    private var request: URLSessionDataTask?
    private var generation = 0
    private var attempts = 0
    private let endpoint = URL(string: "https://ustreamusradio.live/listen-app/now.json")!
    private var title = "UstreamUsRadio", artist = "Live radio"
    private var isActive: Bool { state == "playing" || state == "connecting" }
    init() {
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.addTarget { [weak self] _ in DispatchQueue.main.async { self?.start() }; return .success }
        commands.pauseCommand.addTarget { [weak self] _ in DispatchQueue.main.async { self?.stop() }; return .success }
        commands.stopCommand.addTarget { [weak self] _ in DispatchQueue.main.async { self?.stop() }; return .success }
        commands.togglePlayPauseCommand.addTarget { [weak self] _ in DispatchQueue.main.async { self?.toggle() }; return .success }
        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            if let value = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt, value == AVAudioSession.InterruptionType.began.rawValue { self?.stop() }
        }
    }
    func toggle() { isActive ? stop() : start() }
    func start() {
        if isActive { return }
        state = "connecting"; attempts = 0
        do { try AVAudioSession.sharedInstance().setCategory(.playback, mode: .default); try AVAudioSession.sharedInstance().setActive(true) }
        catch { state = "error"; return }
        connect()
    }
    private func connect() {
        generation += 1; let token = generation
        state = "connecting"; request?.cancel()
        var req = URLRequest(url: endpoint, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        req.httpMethod = "GET"
        request = URLSession.shared.dataTask(with:req) { [weak self] data, response, error in
            DispatchQueue.main.async {
                guard let self, self.generation == token, self.isActive else { return }
                guard error == nil, let data, let http = response as? HTTPURLResponse, http.statusCode == 200,
                      let json = try? JSONSerialization.jsonObject(with:data) as? [String:Any],
                      let raw = json["streamUrl"] as? String, let url = URL(string:raw), url.scheme == "https", url.host != nil else { self.retry(token); return }
                self.updateTrack(json)
                self.prepare(url, token:token)
            }
        }; request?.resume()
    }
    private func prepare(_ url: URL, token: Int) {
        clearPlayer()
        let item = AVPlayerItem(url:url)
        let p = AVPlayer(playerItem:item)
        player = p
        p.automaticallyWaitsToMinimizeStalling = true
        observation = p.observe(\.timeControlStatus, options:[.new]) { [weak self] player, _ in
            DispatchQueue.main.async {
                guard let self, self.generation == token else { return }
                if player.timeControlStatus == .playing { self.state = "playing"; self.attempts = 0; self.publish(); self.startMetadata() }
                else if self.isActive { self.state = "connecting"; self.publish() }
            }
        }
        itemObservation = item.observe(\.status,options:[.new]) { [weak self] item, _ in
            if item.status == .failed { DispatchQueue.main.async { self?.retry(token) } }
        }
        timeout = Timer.scheduledTimer(withTimeInterval:30,repeats:true) { [weak self] _ in
            guard let self, self.generation == token, self.state == "connecting" else {return}
            self.retry(token)
        }
        p.play()
    }
    private func retry(_ token: Int) {
        guard token == generation, isActive else { return }
        clearPlayer(); attempts += 1
        if attempts > 3 { stop(); state = "error"; return }
        state = "connecting"; generation += 1; let next = generation
        DispatchQueue.main.asyncAfter(deadline:.now() + Double(attempts*2)) { [weak self] in
            guard let self, self.generation == next, self.isActive else {return}; self.connect()
        }
    }
    private func updateTrack(_ json:[String:Any]) {
        let track=json["track"] as? [String:Any]; title=track?["title"] as? String ?? "UstreamUsRadio"; artist=track?["artist"] as? String ?? "Live radio"; publish()
    }
    private func startMetadata() {
        guard metaTimer == nil else{return}
        metaTimer = Timer.scheduledTimer(withTimeInterval:20,repeats:true) { [weak self] _ in
            guard let self,self.isActive else{return}
            URLSession.shared.dataTask(with:self.endpoint) { [weak self] data,_,_ in
                if let data, let json = try? JSONSerialization.jsonObject(with:data) as? [String:Any] {
                    DispatchQueue.main.async { if self?.isActive == true {self?.updateTrack(json)} }
                }
            }.resume()
        }
    }
    private func publish() {
        MPNowPlayingInfoCenter.default().nowPlayingInfo=[MPMediaItemPropertyTitle:title,MPMediaItemPropertyArtist:artist,MPNowPlayingInfoPropertyIsLiveStream:true,MPNowPlayingInfoPropertyPlaybackRate:state == "playing" ? 1.0 : 0.0]
    }
    private func clearPlayer() { timeout?.invalidate();timeout=nil;observation?.invalidate();observation=nil;itemObservation?.invalidate();itemObservation=nil;player?.pause();player=nil }
    func stop() { generation += 1; request?.cancel(); clearPlayer();metaTimer?.invalidate();metaTimer=nil;state="idle";MPNowPlayingInfoCenter.default().nowPlayingInfo=nil;try? AVAudioSession.sharedInstance().setActive(false,options:.notifyOthersOnDeactivation) }
}
