# Uploading Fstar Assistant to JetBrains Marketplace

Step-by-step instructions for publishing **Fstar Assistant** (`com.github.daveyostcom.fstarjetbrainsassistant`) to [JetBrains Marketplace](https://plugins.jetbrains.com/) and updating or handing off the listing later.

## 1. Build, Verify, and Preview Locally

From the repository root:

```sh
./gradlew test buildPlugin verifyPlugin
```

This produces:

- **Uploadable plugin archive:** `build/distributions/FstarJetbrainsAssistant-<version>.zip`
- **Local listing preview:** `build/marketplace/listing-preview.html` (generated automatically after `buildPlugin`; open it in a browser to review the public listing in Light/Dark mode and copy portal form fields from the lower **Local Publisher Tools** pane)

Confirm Plugin Verifier reports **Compatible** for both Rider and CLion.

## 2. Push to GitHub First

Push the release commit so JetBrains reviewers can reach your public `LICENSE`, `NOTICE`, `README.md`, and `PluginTutorial.md`:

```sh
git push origin main
```

Verify that https://github.com/daveyostcom/FstarJetbrainsAssistant is **Public**.

## 3. First-Time Upload on JetBrains Marketplace

1. Sign in at https://plugins.jetbrains.com/ with your JetBrains Account.
2. Open your account menu (top right) and select **Upload plugin**.
   - On your first upload, accept the *JetBrains Marketplace Developer Agreement* and create/select your **Vendor profile**.
3. Under **Plugin File**, upload `build/distributions/FstarJetbrainsAssistant-1.0.0.zip`.
   - JetBrains automatically extracts **Name** (`Fstar Assistant`), **Plugin ID**, **Version**, **Vendor Name & URL**, **Description**, **Change Notes**, and **Icons** (`META-INF/pluginIcon.svg` and `pluginIcon_dark.svg`) from the packaged `plugin.xml`.
4. Fill in the remaining upload form fields:
   - **Tags:** `Languages`, `Tools`
   - **License:** **MIT License** — URL: `https://github.com/daveyostcom/FstarJetbrainsAssistant/blob/main/LICENSE`
   - **Source Code:** `https://github.com/daveyostcom/FstarJetbrainsAssistant`
   - **Release Channel:** default (`Stable`)
5. Submit the upload to create the plugin page.

## 4. Complete the Listing in the Plugin Admin Panel

Open the plugin's **Admin Panel** on JetBrains Marketplace and configure:

### General Information → Compatible Products

Uncheck other IDEs so only **Rider** and **CLion** are selected. (`plugin.xml` declares `com.intellij.modules.platform` because depending on both Rider and CLion modules simultaneously would require both at once.)

### General Information → Contacts and Resources

- **Source Code:** `https://github.com/daveyostcom/FstarJetbrainsAssistant`
- **Issue Tracker:** `https://github.com/daveyostcom/FstarJetbrainsAssistant/issues`
- **Documentation:** `https://github.com/daveyostcom/FstarJetbrainsAssistant#readme`

### Media → Screenshots

Upload the three `3000 × 1900` Light-mode screenshots from `docs/screenshots/` in order:

1. `docs/screenshots/01-verification-and-proof-state.png`
2. `docs/screenshots/02-incremental-verification-and-diagnostics.png`
3. `docs/screenshots/03-interface-and-lax-verify.png`

### Getting Started

Paste the following HTML into the **Getting Started** section (also available with a one-click Copy button in `build/marketplace/listing-preview.html` under **Local Publisher Tools → Upload Portal Form Fields**):

```html
<ol>
  <li><b>Install prerequisites:</b> Ensure <b>Node.js 18+</b> and <b>F*</b> (<code>fstar.exe</code> / <code>fstar</code> with matching <b>Z3</b>) are installed. The required <b>LSP4IJ</b> plugin installs automatically.</li>
  <li><b>Verify toolchain paths:</b> Open <b>Settings &rarr; Languages &amp; Frameworks &rarr; F*</b> and confirm the auto-detected F* and Node.js paths (or click <b>Auto-detect</b> / browse manually).</li>
  <li><b>Open an F* file:</b> Open any <code>.fst</code> or <code>.fsti</code> file in Rider or CLion.</li>
  <li><b>Verify interactively:</b> Run <b>Tools &rarr; F* &rarr; Verify to Cursor</b> (<code>Ctrl+.</code>) or <b>Verify Whole File</b> (<code>Ctrl+; Ctrl+V</code>), and watch gutter markers, the status bar, and the <b>F* Proof State</b> tool window.</li>
</ol>
```

## 5. Review & Approval

JetBrains runs automated Plugin Verifier checks followed by a manual first-time review (typically 1–2 business days) and sends approval updates to your JetBrains Account email address.

## 6. Uploading Future Versions or Handing Off Maintenance

- **New version:** Bump `pluginVersion` in `gradle.properties`, update `changeNotes` in `build.gradle.kts` and `CHANGELOG.md`, run `./gradlew test buildPlugin verifyPlugin`, and upload the new ZIP on the plugin's **Versions** tab in the Marketplace Admin Panel.
- **Handing off to a new maintainer:** Either transfer plugin ownership directly to the new maintainer's JetBrains Account/organization via JetBrains Marketplace support (so existing users keep receiving updates seamlessly), or let them publish under their own plugin ID and hide/delete this listing from the Admin Panel.
