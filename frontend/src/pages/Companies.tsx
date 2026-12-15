import { useState } from 'react'
import { Building2 } from 'lucide-react'
import type { CompanyInfo } from '../api/client'
import { useCompanies, useCreateCompany, useRenameCompany } from '../api/hooks'
import { Button, Card, ErrorBox, Field, Input, PageHeader, Spinner, Table, Td, Th } from '../components/ui'
import { dateTime } from '../lib/format'
import { useAuth } from '../state/auth'

const MIN_PASSWORD = 12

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

  return (
    <tr>
      <Td numeric>{company.code}</Td>
      <Td>
        <Input value={name} maxLength={200} onChange={(e) => setName(e.target.value)} aria-label="Name" className="h-8 w-64" />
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
  )
}

function CreateCompany() {
  const create = useCreateCompany()
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [adminUsername, setAdminUsername] = useState('')
  const [adminDisplayName, setAdminDisplayName] = useState('')
  const [adminPassword, setAdminPassword] = useState('')

  const ready =
    code.trim().length >= 2 &&
    name.trim() &&
    adminUsername.trim().length >= 3 &&
    adminDisplayName.trim() &&
    adminPassword.length >= MIN_PASSWORD

  return (
    <Card
      title="Add a company"
      subtitle="It starts with the default profile (8 decimals against 2, HALF_UP). Its admin can change that and add their people."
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
              adminPassword,
            },
            {
              onSuccess: () => {
                setCode('')
                setName('')
                setAdminUsername('')
                setAdminDisplayName('')
                setAdminPassword('')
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
          <Field label="Their admin's first password" hint={`At least ${MIN_PASSWORD} characters. They should change it after signing in.`}>
            <Input type="password" autoComplete="new-password" value={adminPassword} onChange={(e) => setAdminPassword(e.target.value)} />
          </Field>
        </div>
        {create.error && <ErrorBox error={create.error} />}
        <Button type="submit" variant="primary" icon={<Building2 className="size-4" aria-hidden />} busy={create.isPending} disabled={!ready}>
          Add company
        </Button>
      </form>
    </Card>
  )
}
