/**
 * Log in and Sign up, as two screens. Log in asks only for the number and the SMS code; Sign up also asks
 * for a name. The backend checks the number before sending a code, so a number without an account gets
 * "Sign up instead" (and one with an account "Log in instead") without an SMS. Someone invited by phone
 * who logs in without a name is asked for one once, after the code. Which SMS provider sends the code is
 * the backend's choice (APP_OTP_PROVIDER); in local dev the dummy provider's code is 123456.
 */
import { useEffect, useState, type FormEvent } from 'react'
import { api, ApiError, session, type CodePurpose, type LoginResponse, type OtpSent, type User } from '../api'
import { messageOf } from '../hooks'
import { ErrorText } from '../ui'
import { Logo } from '../shell'

type Mode = 'login' | 'signup'

/** A refusal the person fixes by switching screens, keeping the number they typed. */
const SWITCH_ON: Record<string, Mode> = { ACCOUNT_NOT_FOUND: 'signup', ACCOUNT_EXISTS: 'login' }

export default function Login({ onDone }: { onDone: (user: User) => void }) {
  const [mode, setMode] = useState<Mode>('login')
  const [phone, setPhone] = useState('')
  const [otp, setOtp] = useState('')
  const [name, setName] = useState('')
  const [sent, setSent] = useState<OtpSent | null>(null)
  const [wait, setWait] = useState(0)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string>()
  const [switchTo, setSwitchTo] = useState<Mode>()
  /** Logged in, but with no name yet (invited by phone): ask for it before going in. */
  const [unnamed, setUnnamed] = useState<LoginResponse | null>(null)

  // Counts down the resend wait once a second.
  useEffect(() => {
    if (wait <= 0) return
    const timer = window.setTimeout(() => setWait((w) => w - 1), 1000)
    return () => window.clearTimeout(timer)
  }, [wait])

  const run = async (action: () => Promise<void>) => {
    setBusy(true)
    setError(undefined)
    setSwitchTo(undefined)
    try {
      await action()
    } catch (e) {
      setError(messageOf(e))
      if (e instanceof ApiError) setSwitchTo(SWITCH_ON[e.code])
    } finally {
      setBusy(false)
    }
  }

  const changeMode = (next: Mode) => {
    setMode(next)
    setSent(null)
    setOtp('')
    setWait(0)
    setError(undefined)
    setSwitchTo(undefined)
  }

  const sendCode = () => run(async () => {
    const purpose: CodePurpose = mode === 'login' ? 'LOGIN' : 'SIGNUP'
    const result = await api.sendOtp(phone.trim(), purpose)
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
    void run(async () => {
      const login = mode === 'login'
        ? await api.login(phone.trim(), otp.trim())
        : await api.signup(name.trim(), phone.trim(), otp.trim())
      session.save(login)
      if (login.user.name) onDone(login.user)
      else setUnnamed(login)
    })
  }

  const saveName = (e: FormEvent) => {
    e.preventDefault()
    if (!unnamed) return
    void run(async () => {
      const user = await api.updateMe(name.trim())
      session.save({ ...unnamed, user })
      onDone(user)
    })
  }

  const intro = (
    <div className="stack" style={{ gap: 16 }}>
      <div className="brand"><Logo size={56} label="CT logo" /><span><strong>CT: Construction Tracker</strong><span>One record of the build for contractor and owner</span></span></div>
      <p className="muted">Track your house being built: stages, material and payments in one place.</p>
    </div>
  )

  if (unnamed) {
    return (
      <main className="login">
        {intro}
        <form className="form panel" onSubmit={saveName}>
          <h2>What's your name?</h2>
          <p className="muted">People on your sites will see it.</p>
          <label>Your name
            <input autoComplete="name" required autoFocus maxLength={120} value={name}
              onChange={(e) => setName(e.target.value)} />
          </label>
          <button className="btn" type="submit" disabled={busy}>Continue</button>
          <ErrorText error={error} />
        </form>
      </main>
    )
  }

  const signup = mode === 'signup'
  return (
    <main className="login">
      {intro}
      <form className="form panel" onSubmit={submit}>
        <h2>{signup ? 'Sign up' : 'Log in'}</h2>
        {signup && (
          <label>Your name
            <input autoComplete="name" required maxLength={120} readOnly={!!sent} value={name}
              onChange={(e) => setName(e.target.value)} />
          </label>
        )}
        <label>Mobile number
          <input type="tel" inputMode="tel" autoComplete="tel" required readOnly={!!sent} value={phone}
            onChange={(e) => setPhone(e.target.value)} placeholder="98765 43210" />
        </label>
        {sent && (
          <label>Code sent by SMS
            <input inputMode="numeric" autoComplete="one-time-code" required autoFocus maxLength={8}
              value={otp} onChange={(e) => setOtp(e.target.value.replace(/\D/g, ''))} />
            <span className="hint">
              {sent.codeLength} digits, valid for {sent.expiresInMinutes} minutes.
              {import.meta.env.DEV && ' Local testing: 123456.'}
            </span>
          </label>
        )}
        <button className="btn" type="submit" disabled={busy}>
          {!sent ? 'Send code' : signup ? 'Sign up' : 'Log in'}
        </button>
        {sent && (
          <div className="row">
            <button className="btn secondary" type="button" disabled={busy || wait > 0} onClick={() => void sendCode()}>
              {wait > 0 ? `Resend code in ${wait}s` : 'Resend code'}
            </button>
            <button className="btn secondary" type="button" disabled={busy}
              onClick={() => { setSent(null); setOtp(''); setWait(0) }}>
              Change number
            </button>
          </div>
        )}
        <ErrorText error={error} />
        {switchTo && (
          <button className="btn secondary" type="button" onClick={() => changeMode(switchTo)}>
            {switchTo === 'signup' ? 'Sign up with this number' : 'Log in with this number'}
          </button>
        )}
        {!switchTo && <p className="muted">
          {signup ? 'Already have an account? ' : 'New to CT? '}
          <button className="link-button" type="button" onClick={() => changeMode(signup ? 'login' : 'signup')}>
            {signup ? 'Log in' : 'Sign up'}
          </button>
        </p>}
      </form>
    </main>
  )
}
