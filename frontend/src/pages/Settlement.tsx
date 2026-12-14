import { useRef, useState, type DragEvent } from 'react'
import { FileSpreadsheet, FileUp, Shuffle, X } from 'lucide-react'
import { ApiError, type SettlementResult } from '../api/client'
import { useGenerateSettlement, usePrecision, useSettlements, useUploadSettlement, type FaultCounts } from '../api/hooks'
import { SettledFigure } from '../components/figures'
import { Button, Card, Checkbox, Empty, ErrorBox, PageHeader, Spinner, Stepper, Table, Td, Th, clsx } from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { longDate, nextBusinessDay } from '../lib/calendar'
import { count } from '../lib/format'
import { placesDp, placesText, roundingLabel } from '../lib/precision'
import { useSession } from '../state/session'

const NO_FAULTS: FaultCounts = { missing: 0, phantom: 0, tolerance: 0, critical: 0 }
const MAX_BYTES = 2 * 1024 * 1024

export function SettlementPage() {
  const precision = usePrecision()
  const { tradeDate, holidays } = useSession()
  const records = useSettlements(tradeDate)
  const loaded = (records.data?.length ?? 0) > 0
  const [result, setResult] = useState<SettlementResult | null>(null)

  return (
    <>
      <PageHeader
        title="Settlement"
        subtitle={
          tradeDate &&
          `The clearing house’s file for trades on ${longDate(tradeDate)}, which settle on ${longDate(nextBusinessDay(tradeDate, holidays))}.`
        }
      />
      <HowToRead id="settlement">
        <p>
          The <Term k="settlement">settlement</Term> file lists, per stock, how many shares the clearing house settled, to{' '}
          {placesText(precision.settlement)}. Reconciliation compares it with our ledger.
        </p>
        <p>
          There are two ways to load one. <strong>Generate</strong> builds it from our own ledger, rounded the way the
          clearing house would, and can slip in problems on purpose so you can watch them get caught.{' '}
          <strong>Upload</strong> takes a real CSV file. One file per trade date; tick “Replace” to swap it.
        </p>
      </HowToRead>
      {tradeDate && (
        <div className="space-y-6">
          <div className="grid gap-6 lg:grid-cols-2">
            <GenerateCard tradeDate={tradeDate} loaded={loaded} onResult={setResult} />
            <UploadCard tradeDate={tradeDate} loaded={loaded} onResult={setResult} />
          </div>

          {result && (
            <div className="flex items-start justify-between gap-4 rounded-xl border border-line bg-surface px-5 py-4 text-sm" aria-live="polite">
              <div>
                <div className="font-medium">
                  Loaded {count(result.recordsWritten)} records from {result.source === 'FILE' ? 'the uploaded file' : 'the simulator'}
                  {result.replaced > 0 && `, replacing ${count(result.replaced)}`}
                </div>
                {result.injectedFaults.length > 0 ? (
                  <ul className="mt-1 list-disc pl-5 text-ink-2">
                    {result.injectedFaults.map((f) => (
                      <li key={f}>{f}</li>
                    ))}
                  </ul>
                ) : (
                  <div className="mt-1 text-ink-2">No faults injected.</div>
                )}
              </div>
              <Button size="sm" variant="ghost" aria-label="Dismiss" icon={<X className="size-4" />} onClick={() => setResult(null)} />
            </div>
          )}

          <Card
            title="Settlement file on record"
            subtitle={records.data && loaded ? `${count(records.data.length)} symbols · source ${records.data[0]?.source === 'FILE' ? 'uploaded file' : 'simulator'}` : undefined}
            bodyClassName="p-0"
          >
            {records.isPending && <Spinner />}
            {records.error && (
              <div className="p-4">
                <ErrorBox error={records.error} />
              </div>
            )}
            {records.data && !loaded && (
              <Empty title="No settlement loaded for this date" icon={<FileSpreadsheet className="size-6" />}>
                Generate one from the ledger, or upload the clearing house's CSV.
              </Empty>
            )}
            {records.data && loaded && (
              <Table>
                <thead>
                  <tr>
                    <Th>Symbol</Th>
                    <Th align="right">Settled shares ({placesDp(precision.settlement)})</Th>
                    <Th>Settlement date</Th>
                  </tr>
                </thead>
                <tbody>
                  {records.data.map((r) => (
                    <tr key={r.symbol} className="hover:bg-wash">
                      <Td className="font-medium">{r.symbol}</Td>
                      <Td align="right"><SettledFigure value={r.settledShares} /></Td>
                      <Td className="text-ink-2">{longDate(r.settlementDate)}</Td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
          </Card>
        </div>
      )}
    </>
  )
}

function GenerateCard({
  tradeDate,
  loaded,
  onResult,
}: {
  tradeDate: string
  loaded: boolean
  onResult: (r: SettlementResult) => void
}) {
  const generate = useGenerateSettlement()
  const precision = usePrecision()
  const [faults, setFaults] = useState<FaultCounts>(NO_FAULTS)
  const [replace, setReplace] = useState(false)
  const setFault = (k: keyof FaultCounts) => (v: number) => setFaults((f) => ({ ...f, [k]: v }))

  return (
    <Card
      title={<span className="flex items-center gap-2"><Shuffle className="size-4 text-ink-2" aria-hidden /> Generate a file</span>}
      subtitle={`Builds the file from our ledger, rounded to ${placesText(precision.settlement)} (${roundingLabel(precision.rounding).toLowerCase()}). Add problems below to test the engine.`}
    >
      <div className="space-y-1">
        <Stepper label="Missing settlement" hint="Leave a traded symbol out" value={faults.missing} onChange={setFault('missing')} />
        <Stepper label="Phantom settlement" hint="Settle a symbol nobody traded (10 shares)" value={faults.phantom} onChange={setFault('phantom')} />
        <Stepper label="Tolerance breach" hint="Add shares to a symbol: more than rounding, below critical" value={faults.tolerance} onChange={setFault('tolerance')} />
        <Stepper label="Critical breach" hint="Add ten times the critical threshold to a symbol" value={faults.critical} onChange={setFault('critical')} />
      </div>
      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-4">
        <Checkbox
          checked={replace}
          onChange={setReplace}
          label="Replace existing settlement"
          hint={loaded ? 'A file is already loaded for this date' : undefined}
        />
        <Button
          variant="primary"
          busy={generate.isPending}
          disabled={loaded && !replace}
          onClick={() => generate.mutate({ tradeDate, replace, faults }, { onSuccess: onResult })}
        >
          Generate settlement
        </Button>
      </div>
    </Card>
  )
}

function UploadCard({
  tradeDate,
  loaded,
  onResult,
}: {
  tradeDate: string
  loaded: boolean
  onResult: (r: SettlementResult) => void
}) {
  const { actor } = useSession()
  const upload = useUploadSettlement()
  const precision = usePrecision()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [replace, setReplace] = useState(false)
  const [dragging, setDragging] = useState(false)
  const [localError, setLocalError] = useState<string | null>(null)

  const choose = (f: File | undefined) => {
    upload.reset()
    setLocalError(null)
    if (!f) return
    if (f.size > MAX_BYTES) {
      setLocalError('The file is larger than 2 MB.')
      return
    }
    setFile(f)
  }

  const onDrop = (e: DragEvent) => {
    e.preventDefault()
    setDragging(false)
    choose(e.dataTransfer.files[0])
  }

  return (
    <Card
      title={<span className="flex items-center gap-2"><FileUp className="size-4 text-ink-2" aria-hidden /> Upload the clearing house file</span>}
      subtitle={
        <>
          CSV with the header <code className="font-mono">symbol,settled_shares</code>, one row per symbol, at most {placesText(precision.settlement)}.
        </>
      }
    >
      <div
        onDragOver={(e) => {
          e.preventDefault()
          setDragging(true)
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={onDrop}
        className={clsx(
          'flex flex-col items-center justify-center gap-2 rounded-lg border border-dashed px-4 py-8 text-center text-sm',
          dragging ? 'border-series-1 bg-accent-wash' : 'border-axis',
        )}
      >
        <FileSpreadsheet className="size-6 text-ink-2" aria-hidden />
        {file ? (
          <div>
            <span className="font-medium">{file.name}</span>
            <span className="text-ink-2"> · {file.size < 1024 ? `${file.size} bytes` : `${(file.size / 1024).toFixed(1)} KB`}</span>
          </div>
        ) : (
          <div className="text-ink-2">Drop a CSV here, or</div>
        )}
        <Button size="sm" onClick={() => input.current?.click()}>
          {file ? 'Choose another file' : 'Choose a file'}
        </Button>
        <input
          ref={input}
          type="file"
          accept=".csv,text/csv"
          className="hidden"
          onChange={(e) => {
            choose(e.target.files?.[0])
            e.target.value = ''
          }}
        />
      </div>
      {localError && <p className="mt-3 text-sm text-critical-text">{localError}</p>}
      {upload.error && (
        <div className="mt-3">
          <ErrorBox error={upload.error} />
          {upload.error instanceof ApiError && upload.error.status === 409 && (
            <p className="mt-2 text-xs text-ink-2">Tick “Replace existing settlement” to overwrite it.</p>
          )}
        </div>
      )}
      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-line pt-4">
        <Checkbox
          checked={replace}
          onChange={setReplace}
          label="Replace existing settlement"
          hint={loaded ? 'A file is already loaded for this date' : undefined}
        />
        <Button
          variant="primary"
          busy={upload.isPending}
          disabled={!file || (loaded && !replace)}
          onClick={() =>
            file &&
            upload.mutate(
              { file, tradeDate, replace, actor },
              {
                onSuccess: (r) => {
                  setFile(null)
                  onResult(r)
                },
              },
            )
          }
        >
          Upload
        </Button>
      </div>
    </Card>
  )
}
