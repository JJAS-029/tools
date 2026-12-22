// Settings page inside the Zepp app (phone): the PC address and the watch token (Koala y agentes and Gym).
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
      Text({ style: { fontSize: '20px', fontWeight: 'bold', marginBottom: '12px' } }, 'JJAS Tools · Conexión con tu PC'),
      field('Dirección de la PC', 'pc', '192.168.1.7', 'La usan Koala y Gym. Es la dirección de tu PC en el wifi de casa (si cambias de red, cámbiala).'),
      field('Token del reloj', 'token', '8 letras', 'La clave que te da la PC para el reloj. Sirve para leer tu rutina del Gym y aprobar permisos de Claude. Se queda en el teléfono.'),
    ])
  },
})
