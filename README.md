# DigiLocker web app

An offline DigiLocker demo for imported copies. GitHub Pages serves the static interface. The app saves files and profile data in local browser storage without an account or upload endpoint.

Open the project site in Safari and choose **Share → Add to Home Screen → Open as Web App**. Open it online once from its Home Screen icon before using it offline. Import files in **Saved**. The viewer offers a separate full PDF link for Safari.

In **Menu → Encrypted backup & restore**, export a backup and keep its recovery key separately. The app restores its own backups and those from the native DigiLocker beta. Both formats contain documents and document numbers. Profile fields and the photo are separate. Clearing the app’s website data can erase locally saved files.

For a local preview, serve this folder with `python -m http.server 8765 --bind 127.0.0.1` and open `http://127.0.0.1:8765/`. Increment the cache name in `sw.js` when changing files included in the offline cache, and update its explicit file list when adding assets.

