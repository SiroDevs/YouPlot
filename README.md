# YouPlot

For Android beacon API calls, add `SUPABASE_URL` and `SUPABASE_ANON_KEY` to the ignored `local.properties` file. These are public client values; never add the service-role key.

To watch a beacon in the Android app, also set `YOUPLOT_WEB_URL` to the web app origin, for example `https://live.youplot.app`. Development may use `http://10.0.2.2:3000` from the Android emulator. The in-app viewer only opens same-origin `/b/<slug>` links.
