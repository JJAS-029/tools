// Settings page inside the Zepp app (phone): the PC address and the watch token for Koala y agentes.
// Stored on the phone (settingsStorage); the phone-side service reads them, the watch never sees the token.
AppSettingsPage({
  build(props) {
    const get = (k) => props.settingsStorage.getItem(k) || ''
    const field = (label, key, placeholder, hint) => View({ style: { marginBottom: '18px' } }, [
      Text({ style: { fontSize: '15px', fontWeight: 'bold', color: '#222' } }, label),
      TextInput({
        label: '',
        value: get(key),
        placeholder,
        subStyle: { fontSize: '16px', padding: '8px', border: '1px solid #ccc', borderRadius: '8px' },
        onChange: (v) => props.settingsStorage.setItem(key, String(v || '').trim()),
      }),
      Text({ style: { fontSize: '12px', color: '#666' } }, hint),
    ])
    return View({ style: { padding: '16px' } }, [
      Text({ style: { fontSize: '20px', fontWeight: 'bold', marginBottom: '12px' } }, 'JJAS Tools · Koala y agentes'),
      field('Dirección de la PC', 'pc', '192.168.1.7', 'La IP de tu PC con monitor_cel (puerto 4747 si no pones otro). Cambia según la red.'),
      field('Token del reloj', 'token', '8 letras', 'El de ~/.claude/koala/reloj-token en la PC. Solo para aprobar permisos; se queda en el teléfono.'),
    ])
  },
})
