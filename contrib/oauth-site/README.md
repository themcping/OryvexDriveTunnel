# OryvexDriveTunnel information site

This standalone Cloudflare Worker serves the OryvexDriveTunnel overview, Google Drive
privacy disclosure, and terms at `https://oryvexdt.getephemra.com`. It handles no
OryvexDriveTunnel transport traffic, OAuth callbacks, or profile data. The content is
adapted from the draft pages in
[Muvixo/shahablavasani.com PR #1](https://github.com/Muvixo/shahablavasani.com/pull/1).

The Worker has no bindings or secrets. `wrangler.jsonc` attaches only the exact
`oryvexdt.getephemra.com` Custom Domain; Cloudflare creates its DNS record and
certificate. It does not configure any other hostname.

From this directory, with Wrangler authenticated to the account in the config:

```sh
node --check src/index.js
wrangler deploy --dry-run
wrangler deploy
```

After deployment, verify `/`, `/privacy`, and `/terms` return HTTP 200 and
`/oryvexdt` redirects to `/`. Keep the privacy disclosure aligned with changes to
Drive scopes, mailbox metadata, credential storage, and exit behavior.
