// Settings page, shown in the Zepp phone app under Commit's settings. One field: the pairing code from
// Commit on the phone (Settings, Watch, Link watch, Copy code). The side service reads it from
// settingsStorage under "pairing".
//
// Zepp's Text renders inline, so every line of text sits in its own View to get a line break.

AppSettingsPage({
  build(props) {
    const saved = props.settingsStorage.getItem('pairing') || ''
    // Three items (URL, key, watch code), one per line; older codes used "|" between them.
    const linked = saved.split(/[\s|]+/).filter(Boolean).length === 3
    return View({ style: { padding: '16px 20px' } }, [
      View({ style: { marginBottom: '8px' } }, [
        Text({ style: { fontSize: '20px', fontWeight: 'bold' } }, 'Link to Commit'),
      ]),
      View({ style: { marginBottom: '16px' } }, [
        Text(
          { style: { fontSize: '14px', color: '#666' } },
          'On your phone, open Commit, then Settings, Watch. Tap Link watch, then Copy code, and paste it below.',
        ),
      ]),
      TextInput({
        label: 'Pairing code',
        placeholder: 'Paste the code here',
        settingsKey: 'pairing',
        multiline: true,
        rows: 4,
      }),
      View({ style: { marginTop: '12px' } }, [
        Text(
          { style: { fontSize: '14px', color: linked ? '#2f9e72' : '#999' } },
          linked ? 'Code saved. Open Commit on the watch.' : 'No code saved yet.',
        ),
      ]),
    ])
  },
})
