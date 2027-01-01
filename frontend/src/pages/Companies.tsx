import { useState } from 'react'
import { Building2 } from 'lucide-react'
import type { CompanyInfo, Invite } from '../api/client'
import { useCompanies, useCreateCompany, useInviteCompanyAdmin, useRenameCompany } from '../api/hooks'
import { LinkToPassOn, PersonStatusText, SendLinkForm } from '../components/invite'
import { Button, Card, ErrorBox, Field, Input, PageHeader, Spinner, Table, Td, Th } from '../components/ui'
import { dateTime } from '../lib/format'
import { useAuth } from '../state/auth'

/** The companies on this platform. Only the platform admin sees this page. */
export function CompaniesPage() {
  const { isPlatformAdmin } = useAuth()
  const companies = useCompanies(isPlatformAdmin)

  if (!isPlatformAdmin) {
    return (
      <>
        <PageHeader title="Companies" />
        <ErrorBox error={new Error('Only the platform admin can manage companies.')} />
      </>
    )
  }

  return (
    <>
      <PageHeader
        title="Companies"
        subtitle="Each company sees only its own trades, settlements, runs and breaks, and has its own profile."
      />
      <div className="space-y-6">
        <Card title="On this platform">
          {companies.isPending && <Spinner />}
          {companies.error && <ErrorBox error={companies.error} onRetry={() => void companies.refetch()} />}
          {companies.data && (
            <Table>
              <thead>
                <tr>
                  <Th>Code</Th>
                  <Th>Name</Th>
                  <Th>Admins</Th>
                  <Th>Created</Th>
                  <Th />
                </tr>
              </thead>
              <tbody>
                {companies.data.map((c) => (
                  <CompanyRow key={c.code} company={c} />
                ))}
              </tbody>
            </Table>
          )}
        </Card>
        <CreateCompany />
      </div>
    </>
  )
}

function CompanyRow({ company }: { company: CompanyInfo }) {
  const rename = useRenameCompany()
  const [name, setName] = useState(company.name)
  const changed = name.trim() !== company.name
  const { user } = useAuth()
  const invite = useInviteCompanyAdmin()
  const [sendingTo, setSendingTo] = useState<string | null>(null)
  const [toPassOn, setToPassOn] = useState<Invite | null>(null)

  return (
    <>
      <tr>
        <Td numeric>{company.code}</Td>
        <Td>
          <Input value={name} maxLength={200} onChange={(e) => setName(e.target.value)} aria-label="Name" className="h-8 w-64 min-w-40" />
        </Td>
        <Td>
          <ul className="space-y-2">
            {company.admins.map((admin) => (
              <li key={admin.username} className="flex items-center gap-4">
                <div className="min-w-44">
                  <div>
                    {admin.displayName} <span className="font-mono text-xs text-ink-2">{admin.username}</span>
                  </div>
                  {admin.email && <div className="text-xs text-ink-2">{admin.email}</div>}
                  <PersonStatusText status={admin.status} />
                </div>
                {admin.status !== 'DISABLED' && admin.username !== user?.username && (
                  <Button size="sm" onClick={() => setSendingTo(sendingTo === admin.username ? null : admin.username)}>
                    Send link
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </Td>
        <Td>{dateTime(company.createdAt)}</Td>
        <Td align="right">
          <Button
            size="sm"
            variant="primary"
            disabled={!changed || !name.trim()}
            busy={rename.isPending}
            onClick={() => rename.mutate({ code: company.code, name: name.trim() })}
          >
            Rename
          </Button>
        </Td>
      </tr>
      {company.admins.map((admin) => (
        sendingTo === admin.username && (
          <tr key={admin.username}>
            <td colSpan={5} className="border-b border-line bg-wash px-4 py-3">
              <SendLinkForm
                username={admin.username}
                email={admin.email}
                busy={invite.isPending}
                error={invite.error}
                onCancel={() => setSendingTo(null)}
                onSend={(email) =>
                  invite.mutate(
                    { code: company.code, username: admin.username, email },
                    {
                      onSuccess: (result) => {
                        setSendingTo(null)
                        setToPassOn(result.emailed ? null : result)
                      },
                    },
                  )
                }
              />
            </td>
          </tr>
        )
      ))}
      {toPassOn && (
        <tr>
          <td colSpan={5} className="border-b border-line px-4 py-3">
            <LinkToPassOn invite={toPassOn} onDone={() => setToPassOn(null)} />
          </td>
        </tr>
      )}
    </>
  )
}

function CreateCompany() {
  const create = useCreateCompany()
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [adminUsername, setAdminUsername] = useState('')
  const [adminDisplayName, setAdminDisplayName] = useState('')
  const [adminEmail, setAdminEmail] = useState('')
  const [toPassOn, setToPassOn] = useState<Invite | null>(null)

  const ready =
    code.trim().length >= 2 &&
    name.trim() &&
    adminUsername.trim().length >= 3 &&
    adminDisplayName.trim() &&
    adminEmail.trim()

  return (
    <Card
      title="Add a company"
      subtitle="It starts with the default profile (8 decimals against 2, HALF_UP). Its admin gets an email with a link to choose a password, then can change the profile and add their people."
    >
      <form
        className="space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          create.mutate(
            {
              code: code.trim(),
              name: name.trim(),
              adminUsername: adminUsername.trim(),
              adminDisplayName: adminDisplayName.trim(),
              adminEmail: adminEmail.trim(),
            },
            {
              onSuccess: (created) => {
                setToPassOn(created.invite && !created.invite.emailed ? created.invite : null)
                setCode('')
                setName('')
                setAdminUsername('')
                setAdminDisplayName('')
                setAdminEmail('')
              },
            },
          )
        }}
      >
        <div className="grid gap-3 md:grid-cols-2">
          <Field label="Code" hint="Short and permanent, e.g. ACME. Letters, digits and _.">
            <Input value={code} maxLength={50} onChange={(e) => setCode(e.target.value.toUpperCase())} />
          </Field>
          <Field label="Name" hint="e.g. Acme Brokerage">
            <Input value={name} maxLength={200} onChange={(e) => setName(e.target.value)} />
          </Field>
          <Field label="Their admin's username" hint="Lower-case letters, digits, . - _">
            <Input value={adminUsername} maxLength={100} autoComplete="off" onChange={(e) => setAdminUsername(e.target.value)} />
          </Field>
          <Field label="Their admin's name">
            <Input value={adminDisplayName} maxLength={200} onChange={(e) => setAdminDisplayName(e.target.value)} />
          </Field>
          <Field label="Their admin's email" hint="They get a link to choose their own password.">
            <Input type="email" autoComplete="off" value={adminEmail} maxLength={254} onChange={(e) => setAdminEmail(e.target.value)} />
          </Field>
        </div>
        {create.error && <ErrorBox error={create.error} />}
        <Button type="submit" variant="primary" icon={<Building2 className="size-4" aria-hidden />} busy={create.isPending} disabled={!ready}>
          Add company
        </Button>
      </form>
      {toPassOn && (
        <div className="mt-4">
          <LinkToPassOn invite={toPassOn} onDone={() => setToPassOn(null)} />
        </div>
      )}
    </Card>
  )
}
