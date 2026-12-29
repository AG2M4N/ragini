import XCTest

/// Launches the real app in the Simulator, signs in to the disposable test
/// server (native/testserver) and walks the main screens, saving a screenshot
/// of each. It proves the app starts, talks to a server and draws its screens;
/// it is not a substitute for trying the app on a phone.
///
/// The login comes from the environment (xcodebuild passes TEST_RUNNER_FOO to
/// the test as FOO): RAGINI_USER, RAGINI_PASS, and SHOTS_DIR for the pictures.
final class SmokeTests: XCTestCase {
    private var app: XCUIApplication!
    private var shotNumber = 0

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    func testOwnerCanSignInAndSeeEveryTab() throws {
        let env = ProcessInfo.processInfo.environment
        guard let user = env["RAGINI_USER"], let pass = env["RAGINI_PASS"] else {
            throw XCTSkip("RAGINI_USER / RAGINI_PASS are not set")
        }

        app.launch()
        let username = app.textFields.firstMatch
        XCTAssertTrue(username.waitForExistence(timeout: 30), "The login screen did not appear")
        shot("login")

        username.tap()
        username.typeText(user)
        let password = app.secureTextFields.firstMatch
        password.tap()
        password.typeText(pass)

        // The button stays disabled until the app has found the server.
        let signIn = app.buttons["Sign in"].firstMatch
        let enabled = expectation(for: NSPredicate(format: "isEnabled == true"), evaluatedWith: signIn)
        if XCTWaiter().wait(for: [enabled], timeout: 30) != .completed {
            let details = app.buttons["Show details"]
            if details.exists { details.tap() }
            shot("not-connected")
            XCTFail("The app did not connect to the test server, so Sign in stayed disabled")
        }
        signIn.tap()

        // Another test run may hold this account's one session.
        let takeOver = app.buttons["Continue here"]
        if takeOver.waitForExistence(timeout: 5) { takeOver.tap() }

        let recordsTab = tab("Records")
        XCTAssertTrue(recordsTab.waitForExistence(timeout: 30), "Did not reach the main screen after signing in")
        XCTAssertTrue(app.staticTexts["Server online"].waitForExistence(timeout: 40),
                      "The dashboard did not finish loading")
        sleep(2) // let the charts draw
        shot("home")
        app.buttons["Previous week"].tap()
        sleep(1)
        shot("home-week-before")
        XCTAssertTrue(app.buttons["Today ›"].exists, "Another week shows no way back to today")
        app.buttons["Today ›"].tap()
        sleep(1)
        app.swipeUp()
        shot("home-charts")
        app.swipeUp()
        shot("home-lower")

        recordsTab.tap()
        let patient = app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'TESTPATIENT'")).firstMatch
        XCTAssertTrue(patient.waitForExistence(timeout: 20), "Today's seeded records are not listed")
        shot("records")

        patient.tap()
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] 'total charged'")).firstMatch
            .waitForExistence(timeout: 20), "The record's financial summary is not shown")
        shot("record-detail")
        app.swipeUp()
        shot("record-detail-middle")
        app.swipeUp()
        shot("record-detail-lower")
        app.navigationBars.buttons.firstMatch.tap()

        tab("Reports").tap()
        sleep(3)
        shot("reports")

        tab("Account").tap()
        sleep(3)
        shot("account")
        app.swipeUp()
        shot("account-lower")

        try startsWithoutAConnection()
    }

    /// Opened again with no way to the server, the app must show the figures it
    /// had, say how old they are, and show nothing about patients; and it must
    /// catch up by itself once it is connected.
    private func startsWithoutAConnection() throws {
        app.terminate()
        // Launch arguments override the setting: this Simulator is not signed
        // in to Tailscale, so that way there is no connection.
        app.launchArguments = ["-connectionMode", "tailscale"]
        app.launch()
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH 'Numbers from'")).firstMatch
            .waitForExistence(timeout: 10), "The saved figures are not shown without a connection")
        shot("offline-start")
        XCTAssertFalse(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'PATIENT'")).firstMatch.exists,
                       "Patient details were kept on the phone")
        sleep(4)
        shot("offline-settled")

        app.terminate()
        app.launchArguments = []
        app.launch()
        XCTAssertTrue(app.staticTexts["Server online"].waitForExistence(timeout: 40),
                      "The app did not catch up after the connection was back")
        shot("back-online")
    }

    private func tab(_ name: String) -> XCUIElement {
        let inBar = app.tabBars.buttons[name]
        return inBar.exists ? inBar : app.buttons[name].firstMatch
    }

    private func shot(_ name: String) {
        shotNumber += 1
        let image = XCUIScreen.main.screenshot()
        let title = String(format: "%02d-%@", shotNumber, name)
        let attachment = XCTAttachment(screenshot: image)
        attachment.name = title
        attachment.lifetime = .keepAlways
        add(attachment)
        // The Simulator shares the Mac's file system, so the pictures can be
        // written straight to a folder the workflow uploads.
        if let dir = ProcessInfo.processInfo.environment["SHOTS_DIR"] {
            try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            try? image.pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent(title + ".png"))
        }
    }
}
