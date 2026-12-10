# AI Usage Trackers

Track local AI token usage in the IntelliJ IDEA status bar. Start with the
**Today** and **This week** trackers, or create trackers for your own time periods.

**Claude and Antigravity support is experimental.** Contributors with subscriptions
are needed to test it with real usage before verified support can be claimed.

For technical details, see [TECHNICAL.md](TECHNICAL.md).

For building and contributing, see [CONTRIBUTING.md](CONTRIBUTING.md).

Usage data stays local; the plugin does not send it to servers. See the
[Privacy Policy](PRIVACY.md) for data handling and deletion information.

Usage data stays local; the plugin does not send it to servers. See the
[Privacy Policy](PRIVACY.md) for data handling and deletion information.

## Screenshots

![Widget with the quota tooltip open](docs/screenshots/widget-quota-tooltip.png)

![Widget with inline usage and quota values](docs/screenshots/widget-inline.png)

## Install

Requires IntelliJ IDEA **2026.3**.

1. Open **Settings > Plugins** in IntelliJ IDEA.
2. Open the gear menu and choose **Install Plugin from Disk…**.
3. Select `ai-usage-trackers-<version>.zip` and restart the IDE if prompted.

See [JetBrains' installation guide](https://www.jetbrains.com/help/idea/managing-plugins.html#install_plugin_from_disk)
for more help.

## Get started

Open **Settings > Tools > AI Usage Trackers**, or click the vendor name in the status
bar and choose **Settings**.

If you haven’t agreed to local usage processing, click **Review usage agreement**
in the status bar. In **General**, review the disclosure and **Privacy Policy**.
To start processing, select **I agree to local usage processing** and click
**Apply** or **OK**. To withdraw agreement, clear the checkbox and apply. This
stops processing and retains saved history. Agreement is specific to this IDE
installation and excluded from settings sync and configuration exports.

Codex is selected for tracking by default and searches for local Codex logs
automatically after agreement. In **General**, use **Track usage** to turn collection on or off
and **Widget prefix** to change the name shown before the values.

For experimental Claude or Antigravity support, additional accounts, or custom folders, open
**Advanced > Accounts and usage sources**:

1. Choose the vendor and account, or select **Add account**.
2. Add that account's usage folders or files. Keep each account's folders separate.
3. Confirm that the sources belong to the account.
4. Select **Create default trackers for this account** if it has no trackers.
5. Enable **Track usage** for the vendor in **General** and save with **Apply** or **OK**.

Use **Setup instructions…** for vendor-specific steps, including how to use
**Export capture helper and instructions…** for Claude and Antigravity.

Use **Remove account** to remove an unused account after reassigning or removing
its trackers. Imported history is retained. Keep at least one account per vendor;
the original Codex account cannot be removed.

Hover over a setting for a short explanation. Click a category's help icon to
show more help beside its settings, or click its title to collapse or expand it.

## Choose what to display

Use **Displayed vendor** in General, or the widget's **Agents** menu, to switch
between configured, enabled vendors. Other enabled vendors keep collecting usage.
Turn on **Multi-vendor carousel** to rotate between selected vendors automatically.
While hovering the widget, use **Alt+Left/Right** to cycle carousel agents. Scroll
over the agent name or drag it (vertically for Vertical step, horizontally for
other modes) to change agents; dragging applies when you release the button.
Scroll or drag over the agent's ribbon to move through that agent's entries.

The widget follows the IDE's light or dark theme. While hovering the widget,
its agent shortcuts leave the focused editor or tool window unchanged.
If a display change temporarily prevents pointer detection, automatic movement
pauses and resumes when detection recovers.

Each tracker counts usage for its selected account. Choose that account in the
tracker editor. The **Quota account** selector chooses which account's quota
settings you edit.

## Set up trackers

In **Trackers**, add, duplicate, remove, rename, hide, or reorder trackers. Use
the list's move buttons or drag trackers into the order you want. The toolbar
also sorts trackers by duration, shortest first or longest first.

Choose a period type:

- **Calendar periods** count minutes, hours, days, weeks, or months along calendar
  boundaries. Calendar weeks begin on Monday.
- **Elapsed duration** counts a rolling period in minutes, hours, days, or weeks,
  such as the last 24 hours.
- **Follow the weekly quota reset (all days)** follows the selected weekly quota reset.
- **Follow the five-hour quota reset** follows the selected five-hour quota reset.
  Set **Unit** to **Hours** and **Amount** to **5** to see the option on an account
  with a supported five-hour quota scheme.

When **Quota pool** is shown, choose **Use account setting** to follow the
account's quota source, or select a specific pool. The editor hides this choice
when the account setting already selects the only eligible pool for the tracker.

Leave a tracker's **Name** blank to show its value without a status-bar label.
Settings and Usage Info use the tracker period to describe unnamed trackers.

Calendar-day trackers can include all days, Monday–Friday, or days with usage.
For a tracker set to one current calendar day, **Also reset daily usage at weekly
reset** starts the count over when the selected weekly quota resets. This setting
takes precedence over the general allowance reset setting. The usual midnight
boundary applies on other days and when the weekly reset time is unavailable.
Reset-aligned weeks include weekends and holidays. Choose a time zone, or leave
it blank to use your computer's time zone.

To restart current calendar, repeating, and rolling trackers at your allowance
reset, enable **General → Tracker resets → Reset current trackers with allowance**.
The tracker counts usage after the latest weekly or five-hour reset it can
detect for that account and quota pool. A manual reset takes effect after the
plugin receives a quota reading that shows it.

The default tracker limit is five. Raise **Advanced > Tracker limit** to use up
to 32 trackers.

Select **Apply** or **OK** to save tracker changes. **Cancel** discards them.

## Customize the widget

In **Appearance**, change the font size, date and time formats, colors, and
scrolling ribbon. The ribbon is the scrolling area for usage values. Choose
smooth scrolling or steps, and adjust its width and speed or interval.

For each tracker, **Placement** lets you keep it fixed or put it in the ribbon.
Use **Keep outside the ribbon** in Appearance for other values, such as quota
and reset times. The settings preview shows how your choices will look.
When the status bar is short on space, the ribbon can narrow and fixed values
can be shortened. Open **Usage Info** for the full values.

In a tracker's **Status bar** settings, enter **Label text** to make the Label
component available. Tick the components you want to show. In **Component
order**, drag the displayed values left or right and release at the insertion
line. You can also focus a value and press **Alt+Left** or **Alt+Right**.
The row uses collected values and shows a dash when a value is unavailable.
**Show component legend** adds matching colored badges with text to the
component names and values. The choice applies to every tracker in Settings.
You can show the label, token count, weekly usage percentage, and, for eligible
trackers, five-hour usage percentage. Clear
**Usage in tokens** for a percentages-only display. Use a **prefix** field to add a caption to a value, for example `Week: 12%`.

Enable **Advanced tracker layout** in **Advanced** to type an order with
custom separators. Use the references beside the checked components, such as
`$3, $1|$2`. Open the [layout mockups](docs/tracker-layout-mockup.html) for
examples.

In **Appearance**, the global weekly percentage checkbox selects or clears
all eligible tracker and Last request weekly shares. Clearing one individual
checkbox clears the global checkmark and keeps the other selections.

In **Appearance > Coloring**, **Five-hour tracker colors** gives the five-hour
share its own duration-based color on trackers with **Color by quota goal**
enabled. The Appearance option is on by default. Metric dividers use the neutral color.

In **Quota**, choose the account quota limits and which percentages and reset
times to show. The five-hour reset shows hours and minutes; the weekly reset
shows days, hours, and minutes. Choose used or remaining separately for the five-hour quota.
Leave a **Percentage label** or **Reset label** blank to show the value without
its status-bar label.
Enable **Five-hour budget** to show estimated tokens beside that percentage.
The standalone five-hour quota starts with a 20% usage goal in the first reset
hour and adds 20 percentage points for each following hour.
Use **Show last request** in Trackers to add the latest request's token count.
Leave **Last request label** blank to show that count without a label.

## View details and refresh

Click the info or warning button beside the widget to open **Usage Info**.
Its **Usage**, **Warnings**, and **Log Integrity** pages show token totals,
tracker periods, and issues to review.

Warnings clear automatically when the plugin detects that the issue has gone away.
The widget returns to its normal info icon when no outstanding warnings remain.

- **Update View** refreshes the open details and removes warnings that have cleared.
- **Copy Page** copies the selected page.
- **Acknowledge Page** marks that page's outstanding issues as reviewed.
- **Refresh Now**, in the widget menu, requests a new collection.

## Import and export settings

In **Advanced → Settings transfer**, use **Export Settings** to save the selected
tracker or all trackers. You can include appearance settings, vendor labels,
and carousel preferences.

Use **Import Settings** to preview a file and choose whether to merge it with your trackers
or replace them. Review account mappings, then select **Apply** or **OK** to save.
Usage history and source folders are excluded from these files.
Only current-format configuration files can be imported.

## Try synthetic usage

For demonstrations or screenshots, use the [synthetic data generator](tools/synthetic-usage/README.txt).
Edit its JSON config to choose token counts, request ages and quota values for
Codex, Claude and Antigravity, then run `python tools/synthetic-usage/generate.py`.
It requires Python 3.10+ with no extra packages. Use separate demo accounts;
regenerating files does not erase previously imported usage.
## Credits

Licensed under the [MIT License](LICENSE).

See [Third-party notices](THIRD_PARTY_NOTICES.txt) for acknowledgements and licenses.

## Support

Report problems or request features in the
[GitHub issue tracker](https://github.com/ai-usage-contributors/ai-usage-trackers/issues).

See the [GitHub wiki](https://github.com/ai-usage-contributors/ai-usage-trackers/wiki) for setup and troubleshooting.
