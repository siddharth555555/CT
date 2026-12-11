/**
 * Phone login in two steps: send a code by SMS, then enter it. Which SMS provider sends it is the
 * backend's choice (APP_OTP_PROVIDER); in local dev the dummy provider's code is 123456.
 */
import { useEffect, useState, type FormEvent } from 'react'
import { api, session, type OtpSent, type User } from '../api'
import { useAction } from '../hooks'
import { ErrorText } from '../ui'

export default function Login({ onDone }: { onDone: (user: User) => void }) {
  const [phone, setPhone] = useState('')
  const [otp, setOtp] = useState('')
  const [name, setName] = useState('')
  const [sent, setSent] = useState<OtpSent | null>(null)
  const [wait, setWait] = useState(0)
  const action = useAction()

  // Counts down the resend wait once a second.
  useEffect(() => {
    if (wait <= 0) return
    const timer = window.setTimeout(() => setWait((w) => w - 1), 1000)
    return () => window.clearTimeout(timer)
  }, [wait])

  const sendCode = () => action.run(async () => {
    const result = await api.sendOtp(phone.trim())
    setSent(result)
    setOtp('')
    setWait(result.resendInSeconds)
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!sent) {
      void sendCode()
      return
    }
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
          <input type="tel" inputMode="tel" autoComplete="tel" required readOnly={!!sent} value={phone}
            onChange={(e) => setPhone(e.target.value)} placeholder="98765 43210" />
        </label>
        {sent && (
          <>
            <label>Code sent by SMS
              <input inputMode="numeric" autoComplete="one-time-code" required autoFocus maxLength={8}
                value={otp} onChange={(e) => setOtp(e.target.value.replace(/\D/g, ''))} />
              <span className="hint">
                {sent.codeLength} digits, valid for {sent.expiresInMinutes} minutes.
                {import.meta.env.DEV && ' Local testing: 123456.'}
              </span>
            </label>
            <label>Your name <span className="hint">Only needed the first time.</span>
              <input autoComplete="name" value={name} onChange={(e) => setName(e.target.value)} />
            </label>
          </>
        )}
        <button className="btn" type="submit" disabled={action.busy}>{sent ? 'Log in' : 'Send code'}</button>
        {sent && (
          <div className="row">
            <button className="btn secondary" type="button" disabled={action.busy || wait > 0} onClick={() => void sendCode()}>
              {wait > 0 ? `Resend code in ${wait}s` : 'Resend code'}
            </button>
            <button className="btn secondary" type="button" disabled={action.busy}
              onClick={() => { setSent(null); setOtp(''); setWait(0) }}>
              Change number
            </button>
          </div>
        )}
        <ErrorText error={action.error} />
      </form>
    </main>
  )
}
