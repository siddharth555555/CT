/** Phone + OTP login. The backend accepts the dummy OTP from config until a real SMS provider is added. */
import { useState, type FormEvent } from 'react'
import { api, session, type User } from '../api'
import { useAction } from '../hooks'
import { ErrorText } from '../ui'

export default function Login({ onDone }: { onDone: (user: User) => void }) {
  const [phone, setPhone] = useState('')
  const [otp, setOtp] = useState('')
  const [name, setName] = useState('')
  const action = useAction()

  const submit = (e: FormEvent) => {
    e.preventDefault()
    void action.run(async () => {
      const login = await api.login(phone.trim(), otp.trim(), name.trim())
      session.save(login)
      onDone(login.user)
    })
  }

  return (
    <main className="login">
      <div>
        <h1>CT</h1>
        <p className="muted" style={{ marginTop: 8 }}>Track your house being built: stages, orders and payments in one place.</p>
      </div>
      <form className="form" onSubmit={submit}>
        <label>Mobile number
          <input type="tel" inputMode="tel" autoComplete="tel" required value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="98765 43210" />
        </label>
        <label>OTP
          <input inputMode="numeric" autoComplete="one-time-code" required value={otp} onChange={(e) => setOtp(e.target.value)} />
          <span className="hint">Testing: use 123456.</span>
        </label>
        <label>Your name <span className="hint">Only needed the first time.</span>
          <input autoComplete="name" value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        <button className="btn" type="submit" disabled={action.busy}>Log in</button>
        <ErrorText error={action.error} />
      </form>
    </main>
  )
}
