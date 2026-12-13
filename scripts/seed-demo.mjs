// Loads demo data into a locally running CT backend, only through the public API (so every rule applies).
// Usage: node scripts/seed-demo.mjs [http://localhost:8080]. Skips if the owner already has "Sharma house".
// Demo people log in with the dummy OTP 123456; phones are listed in scripts/run-local.sh.

const API = process.argv[2] ?? 'http://localhost:8080'
const OTP = '123456'

const people = {
  owner: { phone: '9876543210', name: 'Siddharth' },
  contractor: { phone: '9811111111', name: 'Mahesh Yadav' },
  architect: { phone: '9822222222', name: 'Neha Kapoor' },
  engineer: { phone: '9833333333', name: 'Rakesh Singh' },
  supervisor: { phone: '9844444444', name: 'Sunil' },
  supplier: { phone: '9855555555', name: 'Ravi Traders' },
  tiles: { phone: '9877777777', name: 'Shree Tiles' },
  admin: { phone: '9800000009', name: 'CT Admin' },
}
const SAND_PHONE = '9866666666' // contact-only supplier: never logs in

async function call(who, method, path, body) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(who ? { Authorization: `Bearer ${who.token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text}`)
  return text ? JSON.parse(text) : undefined
}

// The start of a JPEG: enough for the server's type check. Confirming a truck needs a photo of it.
const JPEG = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0, 16, 0x4a, 0x46, 0x49, 0x46])
async function truckPhoto(who, path) {
  const form = new FormData()
  form.append('file', new Blob([JPEG], { type: 'image/jpeg' }), 'truck.jpg')
  const res = await fetch(`${API}${path}/attachments`, { method: 'POST', headers: { Authorization: `Bearer ${who.token}` }, body: form })
  if (!res.ok) throw new Error(`POST ${path}/attachments -> ${res.status} ${await res.text()}`)
}
/** Photo, then confirm: how the site checks a truck. */
async function confirmTruck(who, truckPath) {
  await truckPhoto(who, truckPath)
  return call(who, 'POST', `${truckPath}/confirm`)
}

/** Signs the person up, or logs them in if the number has already joined (a re-run). */
async function login(p) {
  let r
  try {
    await call(null, 'POST', '/auth/otp/send', { phone: p.phone, purpose: 'SIGNUP' })
    r = await call(null, 'POST', '/auth/signup', { name: p.name, phone: p.phone, otp: OTP })
  } catch (e) {
    if (!String(e.message).includes('ACCOUNT_EXISTS')) throw e
    await call(null, 'POST', '/auth/otp/send', { phone: p.phone, purpose: 'LOGIN' })
    r = await call(null, 'POST', '/auth/login', { phone: p.phone, otp: OTP })
  }
  p.token = r.token
  p.id = r.user.id
}

const daysAgo = (n) => {
  const d = new Date(Date.now() - n * 86_400_000)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** Agreement with the contractor over four rounds; the contractor's last changes wait for the owner. */
async function seedAgreement(P, owner, contractor) {
  const civil = 'Civil work, labour and material for ground + 1 floor.\nSteel: Fe 550D. Cement: OPC 53.\nFinish in 8 months from site start.\nPenalty: Rs 5,000 per week of delay.'
  const ag = await call(owner, 'POST', `${P}/agreements`, { partyUserId: contractor.id, title: 'Civil work', terms: civil, amount: 3800000 })
  await call(contractor, 'POST', `${P}/agreements/${ag.id}/counter`, {
    title: 'Civil work', amount: 4000000, note: 'Monsoon needs two more months; steel prices are up',
    terms: civil.replace('8 months', '10 months').replace('Rs 5,000', 'Rs 2,000'),
  })
  await call(owner, 'POST', `${P}/agreements/${ag.id}/counter`, {
    title: 'Civil work', amount: 3900000, note: '9 months is enough; penalty stays',
    terms: civil.replace('8 months', '9 months'),
  })
  await call(contractor, 'POST', `${P}/agreements/${ag.id}/counter`, {
    title: 'Civil work', amount: 3900000, note: 'Agree on 9 months if the penalty starts after a 2-week grace',
    terms: civil.replace('8 months', '9 months').replace('Penalty: Rs 5,000 per week of delay.', 'Penalty: Rs 5,000 per week of delay, after a 2-week grace.'),
  })

}

const futureDay = (n) => daysAgo(-n)

/**
 * Supplier pages and the marketplace: Ravi and Shree Tiles make their own pages, the owner finds Shree Tiles
 * and orders tiles, payments wait for the supplier to confirm, Ravi enters cash he got, the contractor has
 * old dues and pays Ravi one lump sum, a review with a reply, and a fake page reported to the CT admin.
 * The admin's phone must be in config platform.admins (run-local.sh sets it in the local database only).
 */
async function seedMarket({ P, V, ravi, raviV, order1 }) {
  const { owner, contractor, supplier, tiles, supervisor } = people

  // Ravi's own page: profile, delivery pincodes, catalog, then live.
  await call(supplier, 'POST', '/me/supplier')
  await call(supplier, 'PUT', '/me/supplier/profile', {
    businessName: 'Ravi Traders', city: 'Gurugram', about: 'Cement, steel and bricks for houses in Gurugram since 2009.',
    leadTimeDays: 1, minOrderText: '50 bags of cement', deliveryChargeText: 'Free above Rs 20,000',
    citywide: false, pincodes: ['122016', '122017', '122018', '122011'],
  })
  for (const it of [
    { category: 'CEMENT', name: 'UltraTech PPC', unit: 'BAG', rate: 395, minQty: 50 },
    { category: 'CEMENT', name: 'ACC OPC 53 grade', unit: 'BAG', rate: 410, minQty: 50 },
    { category: 'STEEL', name: 'Jindal TMT Fe 550D 12mm', unit: 'TON', rate: 62000 },
    { category: 'BRICKS', name: 'Red clay bricks, first class', unit: 'NOS', rate: 8, minQty: 2000 },
  ]) await call(supplier, 'POST', '/me/supplier/listings', it)
  await call(supplier, 'POST', '/me/supplier/publish')

  // Shree Tiles signs up on its own and lists tiles and sanitaryware, citywide.
  await call(tiles, 'POST', '/me/supplier')
  await call(tiles, 'PUT', '/me/supplier/profile', {
    businessName: 'Shree Tiles & Sanitary', city: 'Gurugram', about: 'Floor and wall tiles, sanitaryware and fittings.',
    leadTimeDays: 3, citywide: true, pincodes: ['122001'],
  })
  for (const it of [
    { category: 'TILES', name: 'Kajaria vitrified 2x2 ft', unit: 'SQFT', rate: 58, minQty: 200 },
    { category: 'TILES', name: 'Somany wall tile 1x1.5 ft', unit: 'SQFT', rate: 42 },
    { category: 'SANITARYWARE', name: 'Hindware wall-hung WC', unit: 'NOS', rate: 9800 },
  ]) await call(tiles, 'POST', '/me/supplier/listings', it)
  const tilesPage = await call(tiles, 'POST', '/me/supplier/publish')

  // A third page, in another city, that the owner reports as fake.
  const fake = { phone: '9888888888', name: 'Cheap Cement Co' }
  await login(fake)
  await call(fake, 'POST', '/me/supplier')
  await call(fake, 'PUT', '/me/supplier/profile', { businessName: 'Cheapest Cement India', city: 'Delhi', citywide: true, pincodes: ['110001'] })
  await call(fake, 'POST', '/me/supplier/listings', { category: 'CEMENT', name: 'Any cement, lowest price', unit: 'BAG', rate: 150 })
  const fakePage = await call(fake, 'POST', '/me/supplier/publish')
  await call(owner, 'POST', `/market/suppliers/${fakePage.id}/report`, { reason: 'Rate is too low to be real and the phone does not answer.' })

  // The owner finds Shree Tiles in the marketplace, adds it to Sharma house and orders tiles with a date.
  const added = await call(owner, 'POST', `${P}/market/suppliers/${tilesPage.id}/add`)
  let t = await call(owner, 'POST', `${P}/orders`, {
    supplierId: added.supplierId, expectedOn: futureDay(4), notes: 'Ground floor rooms',
    lines: [{ item: 'TILES', itemName: 'Kajaria vitrified 2x2 ft', unit: 'SQFT', quantity: 1200, rate: 58 }],
  })
  const T = `${P}/orders/${t.id}`
  await call(tiles, 'POST', `${T}/accept`, { expectedOn: futureDay(3) })
  t = await call(tiles, 'POST', `${T}/lines/${t.lines[0].id}/delivery`, { quantity: 600, deliveredOn: daysAgo(0) })
  await confirmTruck(supervisor, `${T}/deliveries/${t.lines[0].deliveries[0].id}`)
  await call(owner, 'POST', `${P}/payments`, { orderId: t.id, amount: 20000, mode: 'UPI', kind: 'ADVANCE', paidOn: daysAgo(0), reference: 'UPI 9921' })
  await call(owner, 'PUT', `${T}/review`, { rating: 5, comment: 'Came a day early and the boxes were well packed.' })

  // Ravi confirms the first advance; the UPI part payment still waits for him. He also enters cash he got.
  const rows = await call(supplier, 'GET', '/me/supplier/payments?state=PENDING')
  const advance = rows.flatMap((r) => r.payments).find((x) => x.amount === 50000)
  if (advance) await call(supplier, 'POST', `${P}/payments/${advance.id}/confirm`)
  await call(supplier, 'POST', `${P}/orders/${order1}/receipts`, { amount: 10000, mode: 'CASH', receivedOn: daysAgo(2), note: 'Cash at the shop' })
  const review = await call(owner, 'PUT', `${P}/orders/${order1}/review`, { rating: 4, comment: 'Good steel. One cement truck was short, sorted out fast.' })
  await call(supplier, 'POST', `/me/supplier/reviews/${review.id}/reply`, { reply: 'Thank you, sir. We recount every truck now.' })

  // The contractor's old khata with Ravi, then one lump sum split across what's due.
  await call(contractor, 'POST', `${V}/suppliers/${raviV.supplierId}/opening-balance`, { amount: 15000, note: 'Old khata before CT' })
  await call(contractor, 'POST', `/me/dealers/${ravi.supplierId}/lump-sum`, { amount: 25000, mode: 'UPI', reference: 'UPI 5512' })
}

async function main() {
  for (const p of Object.values(people)) await login(p)
  const { owner, contractor, architect, engineer, supervisor, supplier } = people

  const existing = (await call(owner, 'GET', '/projects')).find((p) => p.name === 'Sharma house')
  if (existing) {
    // Data from an older demo: add what later versions added, then stop.
    const P = `/projects/${existing.id}`
    if ((await call(owner, 'GET', `${P}/agreements?size=1`)).total === 0) {
      await seedAgreement(P, owner, contractor)
      console.log('Demo data was there; added the contractor agreement (round 4).')
    } else {
      console.log('Demo data is already there.')
    }
    return
  }

  // Project, people and suppliers. Ravi has logged in above, so he is a registered supplier.
  const project = await call(owner, 'POST', '/projects', {
    name: 'Sharma house', projectType: 'NEW_BUILD', contractType: 'LABOUR_MATERIAL', floors: 2,
    contractValue: 3800000, budget: 4200000, startDate: daysAgo(58),
    attributes: { ADDRESS: 'Plot 14, Sector 21', CITY: 'Gurugram', PINCODE: '122016' },
  })
  const P = `/projects/${project.id}`
  for (const [p, role] of [[contractor, 'CONTRACTOR'], [architect, 'ARCHITECT'], [engineer, 'ENGINEER'], [supervisor, 'SUPERVISOR']]) {
    await call(owner, 'POST', `${P}/members`, { phone: p.phone, name: p.name, role })
  }
  const ravi = await call(owner, 'POST', `${P}/suppliers`, { phone: supplier.phone, name: supplier.name, items: ['CEMENT', 'STEEL', 'BRICKS'] })
  const gupta = await call(owner, 'POST', `${P}/suppliers`, { phone: SAND_PHONE, name: 'Gupta Sand Supply', items: ['SAND'] })

  // Stages: planning done, then site work started, structure up to the ground-floor columns, slab curing.
  const stages = await call(owner, 'GET', `${P}/stages`)
  const stage = (code, floor = null) => stages.find((s) => s.stageCode === code && s.floor === floor)
  const signer = { OWNER: owner, ENGINEER: engineer, SUPERVISOR: supervisor }
  const finish = async (s) => {
    await call(owner, 'PUT', `${P}/stages/${s.id}`, { status: 'IN_PROGRESS' })
    if (s.signoffRole) await call(signer[s.signoffRole], 'POST', `${P}/stages/${s.id}/sign-off`)
    await call(owner, 'PUT', `${P}/stages/${s.id}`, { status: 'DONE' })
  }
  for (const s of stages.filter((x) => x.phase === 'PLANNING')) await finish(s)
  await call(owner, 'POST', `${P}/start`)
  for (const code of ['SITE_PREPARATION', 'EXCAVATION', 'FOUNDATION', 'PLINTH_BEAM_BACKFILL']) await finish(stage(code))
  await finish(stage('COLUMNS', 0))
  const slab = stage('SLAB', 0)
  await call(contractor, 'PUT', `${P}/stages/${slab.id}`, { status: 'IN_PROGRESS' })

  // Payment terms: an advance agreed, asked, approved and paid; the slab terms waiting for the owner;
  // the design fee asked by the architect and waiting for approval.
  const advance = await call(owner, 'POST', `${P}/milestones`, { title: 'Advance', amount: 280000, payeeUserId: contractor.id })
  await call(contractor, 'POST', `${P}/milestones/${advance.id}/accept`)
  await call(contractor, 'POST', `${P}/milestones/${advance.id}/request`)
  await call(owner, 'POST', `${P}/milestones/${advance.id}/approve`)
  await call(owner, 'POST', `${P}/payments`, { milestoneId: advance.id, amount: 280000, mode: 'BANK_TRANSFER', kind: 'FINAL', paidOn: daysAgo(56), reference: 'NEFT 4471' })
  await call(contractor, 'POST', `${P}/milestones`, {
    title: 'Ground-floor slab', amount: 300000, payeeUserId: contractor.id, stageId: slab.id,
    terms: 'Casting of the ground-floor slab, including shuttering and steel binding.\nPaid once the engineer signs off and curing is over.',
  })
  const design = await call(owner, 'POST', `${P}/milestones`, { title: 'Design fee', amount: 45000, payeeUserId: architect.id })
  await call(architect, 'POST', `${P}/milestones/${design.id}/accept`)
  await call(architect, 'POST', `${P}/milestones/${design.id}/request`)

  await seedAgreement(P, owner, contractor)

  // Order 1 (Ravi): cement and steel, partly delivered, one delivery not checked yet, part paid.
  let o = await call(owner, 'POST', `${P}/orders`, {
    supplierId: ravi.supplierId, lines: [
      { item: 'CEMENT', unit: 'BAG', quantity: 300, rate: 410 },
      { item: 'STEEL', unit: 'TON', quantity: 4, rate: 62000 },
    ],
  })
  const o1 = o.id
  const O = `${P}/orders/${o.id}`
  await call(supplier, 'POST', `${O}/accept`)
  const [cement, steel] = o.lines
  // Each delivery is one truck; the site checks each truck. Locations are near the site in Gurugram.
  const site = { latitude: 28.4595, longitude: 77.0266 }
  const lastTruck = (order, line) => order.lines.find((l) => l.id === line.id).deliveries.at(-1).id
  o = await call(supplier, 'POST', `${O}/lines/${steel.id}/delivery`, { quantity: 4, deliveredOn: daysAgo(20), ...site, billNo: 'B-2190', billDate: daysAgo(20), billAmount: 248000 })
  await confirmTruck(supervisor, `${O}/deliveries/${lastTruck(o, steel)}`)
  o = await call(supplier, 'POST', `${O}/lines/${cement.id}/delivery`, { quantity: 100, deliveredOn: daysAgo(15), ...site })
  await confirmTruck(supervisor, `${O}/deliveries/${lastTruck(o, cement)}`)
  // The second cement truck was counted short on site; Ravi recounted and the site confirmed.
  o = await call(supplier, 'POST', `${O}/lines/${cement.id}/delivery`, { quantity: 70, deliveredOn: daysAgo(15), ...site })
  const short = lastTruck(o, cement)
  await call(supervisor, 'POST', `${O}/deliveries/${short}/dispute`)
  await call(supplier, 'PUT', `${O}/deliveries/${short}`, { quantity: 60 })
  await confirmTruck(supervisor, `${O}/deliveries/${short}`)
  await call(supplier, 'POST', `${O}/lines/${cement.id}/delivery`, { quantity: 120, deliveredOn: daysAgo(1) })
  // Ravi billed all 300 bags though 280 have come: shows as "bill too high" until the rest arrives.
  await call(supplier, 'PUT', `${O}/lines/${cement.id}/bill`, { billNo: 'B-2231', billDate: daysAgo(1), billAmount: 123000 })
  await call(owner, 'POST', `${P}/payments`, { orderId: o.id, amount: 50000, mode: 'BANK_TRANSFER', kind: 'ADVANCE', paidOn: daysAgo(22) })
  await call(owner, 'POST', `${P}/payments`, { orderId: o.id, amount: 279000, mode: 'UPI', kind: 'PART', paidOn: daysAgo(4), reference: 'UPI 3381' })

  // Order 2 (Gupta, contact only): the owner accepts and records for him; delivered, checked, part paid.
  o = await call(owner, 'POST', `${P}/orders`, { supplierId: gupta.supplierId, lines: [{ item: 'SAND', unit: 'TRUCK', quantity: 6, rate: 4500 }] })
  await call(owner, 'POST', `${P}/orders/${o.id}/accept`)
  o = await call(owner, 'POST', `${P}/orders/${o.id}/lines/${o.lines[0].id}/delivery`, { quantity: 6, deliveredOn: daysAgo(12) })
  await confirmTruck(supervisor, `${P}/orders/${o.id}/deliveries/${o.lines[0].deliveries[0].id}`)
  await call(owner, 'POST', `${P}/payments`, { orderId: o.id, amount: 15000, mode: 'CASH', kind: 'PART', paidOn: daysAgo(11) })

  // Daily log: what the contractor used yesterday and today (only these two days are open).
  // Bricks from the old stock were never ordered here, so they show as a "used more than delivered" alert.
  await call(contractor, 'PUT', `${P}/daily-logs/${daysAgo(1)}`, {
    items: [{ item: 'CEMENT', unit: 'BAG', quantity: 40 }, { item: 'STEEL', unit: 'TON', quantity: 0.6 },
      { item: 'SAND', unit: 'TRUCK', quantity: 1 }, { item: 'BRICKS', unit: 'NOS', quantity: 500 }],
    note: 'Slab shuttering and steel binding',
  })
  await call(contractor, 'PUT', `${P}/daily-logs/${daysAgo(0)}`, {
    items: [{ item: 'CEMENT', unit: 'BAG', quantity: 35 }], note: 'Slab casting, first half',
  })

  // Order 3 (Ravi): bricks, just placed, waiting for Ravi to accept.
  await call(contractor, 'POST', `${P}/orders`, { supplierId: ravi.supplierId, lines: [{ item: 'BRICKS', unit: 'NOS', quantity: 12000, rate: 8 }] })

  // A second site, still in planning, with the architect working on the design.
  const flat = await call(owner, 'POST', '/projects', { name: 'Flat 1204, DLF Park', projectType: 'RENOVATION', contractValue: 900000 })
  await call(owner, 'POST', `/projects/${flat.id}/members`, { phone: architect.phone, name: architect.name, role: 'ARCHITECT' })

  // A third site set up by the contractor himself (labour + material), with the owner invited. A truck
  // of cement is logged as it arrives, with no order before; its rate and bill stay with the contractor.
  const verma = await call(contractor, 'POST', '/projects', {
    name: 'Verma house, Sector 57', projectType: 'NEW_BUILD', floors: 1, contractType: 'LABOUR_MATERIAL',
    myRole: 'CONTRACTOR', ownerPhone: owner.phone,
  })
  const V = `/projects/${verma.id}`
  await call(contractor, 'POST', `${V}/start`)
  const raviV = await call(contractor, 'POST', `${V}/suppliers`, { phone: supplier.phone, name: supplier.name, items: ['CEMENT'] })
  const truck = await call(contractor, 'POST', `${V}/deliveries`, {
    supplierId: raviV.supplierId, item: 'CEMENT', unit: 'BAG', rate: 395,
    delivery: { quantity: 120, latitude: 28.4089, longitude: 77.0418, billNo: 'RT-2210', billAmount: 47400 },
  })
  await call(contractor, 'POST', `${V}/payments`, { orderId: truck.id, amount: 20000, mode: 'CASH', kind: 'PART' })

  await seedMarket({ P, V, ravi, raviV, order1: o1 })

  console.log('Demo data loaded: 3 sites, 8 people, 3 supplier pages in the marketplace (one reported), 5 orders, 1 agreement (round 4), 3 payment terms, payments waiting for the supplier, a review, old dues and a lump sum.')
}

main().catch((e) => {
  console.error(`Demo data failed: ${e.message}`)
  process.exit(1)
})
