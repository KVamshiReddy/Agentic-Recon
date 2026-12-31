import { useEffect, useRef, useState, type ComponentProps, type DragEvent } from 'react'
import {
  ChevronRight,
  CircleCheck,
  CircleQuestionMark,
  FileSpreadsheet,
  FileUp,
  History,
  Shuffle,
  Sparkles,
  UserCheck,
  X,
  type LucideIcon,
} from 'lucide-react'
import { ApiError, type ColumnMapping, type MappingSource, type SettlementPreview, type SettlementResult } from '../api/client'
import {
  useGenerateSettlement,
  usePrecision,
  usePreviewSettlement,
  useSettlements,
  useUploadSettlement,
  type FaultCounts,
} from '../api/hooks'
import { Chip } from '../components/badges'
import { SettledFigure } from '../components/figures'
import {
  Button,
  Card,
  Checkbox,
  Empty,
  ErrorBox,
  Field,
  PageHeader,
  Select,
  Spinner,
  Stepper,
  Table,
  Td,
  Th,
  clsx,
} from '../components/ui'
import { HowToRead, Term } from '../components/help'
import { longDate, settlementDate } from '../lib/calendar'
import { count } from '../lib/format'
import { placesDp, placesText, roundingLabel } from '../lib/precision'
import { useSession } from '../state/session'

const NO_FAULTS: FaultCounts = { missing: 0, phantom: 0, tolerance: 0, critical: 0 }
const MAX_BYTES = 2 * 1024 * 1024

export function SettlementPage() {
  const precision = usePrecision()
  const { tradeDate, settlementHolidays } = useSession()
  const records = useSettlements(tradeDate)
  const loaded = (records.data?.length ?? 0) > 0
  const [result, setResult] = useState<SettlementResult | null>(null)

  return (
    <>
      <PageHeader
        title="Load clearing house settlement"
        subtitle={
          tradeDate &&
          `The clearing house’s file for trades on ${longDate(tradeDate)}, which settle on ${longDate(settlementDate(tradeDate, settlementHolidays))}.`
        }
      />
      <HowToRead>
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
          <UploadCard tradeDate={tradeDate} loaded={loaded} onResult={setResult} />
          <details className="group/generate">
            <summary className="inline-flex cursor-pointer list-none items-center gap-1.5 text-sm font-semibold text-accent-text [&::-webkit-details-marker]:hidden">
              <ChevronRight className="size-4 transition-transform duration-200 group-open/generate:rotate-90" aria-hidden />
              No file yet? Generate one from our ledger
            </summary>
            <div className="fade-in mt-3">
              <GenerateCard tradeDate={tradeDate} loaded={loaded} onResult={setResult} />
            </div>
          </details>

          {result && (
            <div className="flex items-start justify-between gap-4 rounded-lg border border-line bg-surface px-5 py-4 text-sm" aria-live="polite">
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
  const upload = useUploadSettlement()
  const preview = usePreviewSettlement()
  const precision = usePrecision()
  const input = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  /** Columns the person picked; null lets the backend find them. */
  const [chosen, setChosen] = useState<ColumnMapping | null>(null)
  /** Ticked once the person has checked an AI suggestion. */
  const [checked, setChecked] = useState(false)
  const [replace, setReplace] = useState(false)
  const [dragging, setDragging] = useState(false)
  const [localError, setLocalError] = useState<string | null>(null)

  const runPreview = (f: File, mapping: ColumnMapping | null) => {
    upload.reset()
    setChecked(false)
    preview.mutate({ file: f, tradeDate, mapping })
  }

  // Which rows are valid depends on the trade date, so check the file again when it changes.
  useEffect(() => {
    if (file) runPreview(file, chosen)
  }, [tradeDate])

  const choose = (f: File | undefined) => {
    upload.reset()
    preview.reset()
    setLocalError(null)
    if (!f) return
    if (f.size > MAX_BYTES) {
      setLocalError('The file is larger than 2 MB.')
      return
    }
    setFile(f)
    setChosen(null)
    runPreview(f, null)
  }

  const chooseColumns = (mapping: ColumnMapping) => {
    if (!file) return
    setChosen(mapping)
    runPreview(file, mapping)
  }

  const result = preview.data
  const needsCheck = result?.mappingSource === 'AI'
  const canLoad =
    !!file && !!result && result.ready && !preview.isPending && (!loaded || replace) && (!needsCheck || checked)

  const onDrop = (e: DragEvent) => {
    e.preventDefault()
    setDragging(false)
    choose(e.dataTransfer.files[0])
  }

  return (
    <Card
    >
      <div
        onDragOver={(e) => {
          e.preventDefault()
          setDragging(true)
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={onDrop}
        className={clsx(
          'flex flex-col items-center justify-center gap-3 rounded-lg border-2 border-dashed px-4 py-10 text-center transition-colors duration-150',
          dragging ? 'border-house bg-[color-mix(in_srgb,var(--house)_8%,white)]' : 'border-axis bg-plane',
        )}
      >
        <FileUp className={clsx('size-8 text-ledger transition-transform duration-200', dragging && '-translate-y-1')} aria-hidden />
        {file ? (
          <div>
            <span className="font-medium">{file.name}</span>
            <span className="text-ink-2"> · {file.size < 1024 ? `${file.size} bytes` : `${(file.size / 1024).toFixed(1)} KB`}</span>
          </div>
        ) : (
          <div>
            <div className="font-semibold">Drop the clearing house CSV file here</div>
            <div className="mt-1 text-sm text-ink-2">
              One row per symbol, with its settled shares, at most {placesText(precision.settlement)}. You check the
              columns before anything is loaded.
            </div>
          </div>
        )}
        <Button onClick={() => input.current?.click()}>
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
      {preview.error && (
        <div className="mt-3">
          <ErrorBox error={preview.error} />
        </div>
      )}
      {file && preview.isPending && !result && (
        <div className="mt-3">
          <Spinner label="Reading the file" />
        </div>
      )}
      {file && result && (
        <ColumnsPanel
          result={result}
          chosen={chosen}
          busy={preview.isPending}
          onChoose={chooseColumns}
        />
      )}
      {file && result && needsCheck && result.ready && (
        <div className="mt-3">
          <Checkbox
            checked={checked}
            onChange={setChecked}
            label="I’ve checked the columns and the sample rows"
            hint="The AI only suggested these columns. Load the file once you agree with them."
          />
        </div>
      )}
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
          disabled={!canLoad}
          onClick={() =>
            file &&
            result &&
            upload.mutate(
              {
                file,
                tradeDate,
                replace,
                mapping: result.mapping,
                mappingSource: result.mappingSource,
                fileHash: result.fileHash,
              },
              {
                onSuccess: (r) => {
                  setFile(null)
                  setChosen(null)
                  preview.reset()
                  onResult(r)
                },
              },
            )
          }
        >
          {result && result.validRows > 0 ? `Load ${count(result.validRows)} positions` : 'Load'}
        </Button>
      </div>
    </Card>
  )
}

const SOURCE: Record<MappingSource, { tone: ComponentProps<typeof Chip>['tone']; icon: LucideIcon; label: string }> = {
  SAVED: { tone: 'good', icon: History, label: 'Saved from an earlier file' },
  KNOWN_NAMES: { tone: 'good', icon: CircleCheck, label: 'Recognised column names' },
  AI: { tone: 'warning', icon: Sparkles, label: 'Suggested by AI: check it' },
  MANUAL: { tone: 'info', icon: UserCheck, label: 'Your choice' },
  NONE: { tone: 'serious', icon: CircleQuestionMark, label: 'Choose the columns' },
}

const NO_COLUMNS: ColumnMapping = { symbolColumn: '', quantityColumn: '', tradeDateColumn: null }

/**
 * The preview of an uploaded file: which column is which (changeable), where
 * that came from, the first positions as they would be stored, and every problem.
 */
function ColumnsPanel({
  result,
  chosen,
  busy,
  onChoose,
}: {
  result: SettlementPreview
  chosen: ColumnMapping | null
  busy: boolean
  onChoose: (m: ColumnMapping) => void
}) {
  const current = chosen ?? result.mapping ?? NO_COLUMNS
  const columns = result.columns.filter((c) => c !== '')
  const source = SOURCE[result.mappingSource]
  const hiddenErrors = result.errorCount - result.errors.length

  const options = (placeholder: string) => (
    <>
      <option value="">{placeholder}</option>
      {columns.map((c) => (
        <option key={c} value={c}>
          {c}
        </option>
      ))}
    </>
  )

  return (
    <div className="mt-4 space-y-4 rounded-lg border border-line p-4" aria-busy={busy}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <Chip tone={source.tone} icon={source.icon} label={source.label} />
        {busy && <span className="text-xs text-ink-2">Checking…</span>}
      </div>
      {result.mappingNote && <p className="text-sm text-ink-2">{result.mappingNote}</p>}

      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Symbol">
          <Select value={current.symbolColumn} onChange={(e) => onChoose({ ...current, symbolColumn: e.target.value })}>
            {options('Choose…')}
          </Select>
        </Field>
        <Field label="Settled shares">
          <Select value={current.quantityColumn} onChange={(e) => onChoose({ ...current, quantityColumn: e.target.value })}>
            {options('Choose…')}
          </Select>
        </Field>
        <Field label="Trade date" hint="Optional: every row must be for this date">
          <Select
            value={current.tradeDateColumn ?? ''}
            onChange={(e) => onChoose({ ...current, tradeDateColumn: e.target.value === '' ? null : e.target.value })}
          >
            {options('None')}
          </Select>
        </Field>
      </div>

      {result.mapping && (
        <p className="text-sm">
          <span className="font-medium">{count(result.validRows)}</span> of {count(result.totalRows)} rows are ready to load
          {result.errorCount > 0 && <>, <span className="font-medium">{count(result.errorCount)}</span> have problems</>}.
        </p>
      )}

      {result.sample.length > 0 && (
        <div className="overflow-hidden rounded-lg border border-line">
          <Table>
            <thead>
              <tr>
                <Th>Line</Th>
                <Th>Symbol</Th>
                <Th align="right">Settled shares</Th>
              </tr>
            </thead>
            <tbody>
              {result.sample.map((row) => (
                <tr key={row.line}>
                  <Td className="text-ink-2">{row.line}</Td>
                  <Td className="font-medium">{row.symbol}</Td>
                  <Td align="right"><SettledFigure value={row.settledShares} /></Td>
                </tr>
              ))}
            </tbody>
          </Table>
        </div>
      )}

      {result.errors.length > 0 && (
        <div className="text-sm">
          <div className="font-medium text-critical-text">Fix these before loading</div>
          <ul className="mt-1 list-disc pl-5 text-ink-2">
            {result.errors.map((e) => (
              <li key={e}>{e}</li>
            ))}
          </ul>
          {hiddenErrors > 0 && <p className="mt-1 text-ink-2">and {count(hiddenErrors)} more.</p>}
        </div>
      )}
    </div>
  )
}
