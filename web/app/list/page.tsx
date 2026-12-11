"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { useTable } from "@/lib/data/store";
import { deleteListItem, placeOf, reorderListItems, restoreListItem, saveListItem, setListItemDone } from "@/lib/data/lists";
import { cssColor } from "@/lib/domain/format";
import { MIN_QUERY, fullAddress, mapsUrl, suggestPlaces, type Place } from "@/lib/domain/places";
import { plainText } from "@/lib/domain/richtext";
import type { ListItem } from "@/lib/domain/types";
import { usePageTitle } from "@/components/AppShell";
import { CommitmentDialog } from "@/components/CommitmentDialog";
import { DescriptionField } from "@/components/DescriptionField";
import { PlacePicker, PlacePreview } from "@/components/PlaceMap";
import { useCommitments } from "@/components/Nav";
import { OFFLINE_REASON, useOnline } from "@/components/Online";
import { SortableList } from "@/components/Sortable";
import { useToast } from "@/components/Toast";
import { BackLink, Button, Dialog, EmptyText, ErrorText, Field, IconButton, IconTile, Icons, Loading, PageTitle, RoundAdd, TextField, TextTabs, TodoCheckbox, fieldClass, useAction } from "@/components/ui";

/**
 * A list (commitment type "list"), as on the phone: entries with a title, an optional place and
 * notes, no dates. Ticked ones move to Done. Click a row to edit it, its place to open Google Maps;
 * drag the grip to reorder what's open.
 */
export default function ListPage() {
  const id = useSearchParams().get("id");
  const commitmentsQ = useTable("commitments");
  const itemsQ = useTable("list_items");
  const commitments = useCommitments();
  const commitment = commitmentsQ.data?.find((c) => c.id === id);
  usePageTitle(commitment?.name ?? "List");
  const qc = useQueryClient();
  const toast = useToast();
  const online = useOnline();
  const [tab, setTab] = useState<"open" | "done">("open");
  const [editingList, setEditingList] = useState(false);
  const [editing, setEditing] = useState<ListItem | "new" | null>(null);

  const all = useMemo(() => (itemsQ.data ?? []).filter((i) => i.commitment_id === id), [itemsQ.data, id]);
  const open = all.filter((i) => i.done_at == null).sort((a, b) => a.sort_order - b.sort_order || a.title.localeCompare(b.title));
  const done = all.filter((i) => i.done_at != null).sort((a, b) => b.done_at! - a.done_at!);

  if (commitmentsQ.isPending || itemsQ.isPending) return <Loading />;
  if (!commitment || commitment.archived) {
    return <EmptyText>This list doesn&apos;t exist any more. <Link href="/" className="font-bold hover:underline">Back to Groups</Link></EmptyText>;
  }

  const summary = all.length === 0 ? "Nothing on it yet." : open.length === 0 ? "All ticked off."
    : done.length === 0 ? `${open.length} on the list.` : `${open.length} to go, ${done.length} done.`;
  const accent = cssColor(commitment.color);
  const fail = () => toast({ message: "Couldn't save. Check your connection." });
  const toggle = (item: ListItem, on: boolean) => setListItemDone(qc, item.id, on).catch(fail);
  const row = (item: ListItem, handle?: React.ReactNode) => (
    <EntryRow item={item} accent={accent} handle={handle} online={online} onToggle={(on) => toggle(item, on)} onEdit={() => setEditing(item)} />
  );
  const shown = tab === "open" ? open : done;

  return (
    <div className="flex flex-col gap-8">
      <div className="flex items-start gap-4">
        <div className="min-w-0 flex-1">
          <PageTitle title={commitment.name} before={<BackLink href="/" label="Groups" />} summary={summary}>
            <IconButton label={`Edit ${commitment.name}`} onClick={() => setEditingList(true)}>{Icons.pencil}</IconButton>
          </PageTitle>
        </div>
        <RoundAdd label={`Add to ${commitment.name}`} className="mt-15" disabled={!online} title={online ? `Add to ${commitment.name}` : OFFLINE_REASON}
          onClick={() => setEditing("new")} />
      </div>

      <div className="flex flex-col gap-2">
        <TextTabs label="Show" value={tab} onChange={setTab} items={[{ id: "open", label: "Open" }, { id: "done", label: "Done" }]} />
        {shown.length === 0 ? (
          <p className="py-2 text-body-l text-text-strong">
            {tab === "done" ? "Nothing ticked off yet." : all.length === 0 ? "Add the first thing with +." : "Everything's ticked off."}
          </p>
        ) : tab === "open" ? (
          <SortableList items={open} getId={(i) => i.id} getLabel={(i) => i.title} className="flex flex-col"
            onReorder={(ids) => reorderListItems(qc, open, ids).catch(() => toast({ message: "Couldn't save the order. Check your connection." }))}
            renderItem={(item, handle) => row(item, handle)} />
        ) : (
          <ul className="flex flex-col">{done.map((item) => <li key={item.id}>{row(item)}</li>)}</ul>
        )}
      </div>

      <CommitmentDialog open={editingList} onClose={() => setEditingList(false)} commitment={commitment}
        nextSortOrder={commitments.length ? Math.max(...commitments.map((c) => c.sort_order)) + 1 : 0} />
      <Dialog open={editing != null} onClose={() => setEditing(null)} title={editing === "new" ? "New item" : "Edit item"}>
        {editing != null && (
          <EntryForm item={editing === "new" ? null : editing} commitmentId={commitment.id} all={all} onClose={() => setEditing(null)} />
        )}
      </Dialog>
    </div>
  );
}

/** Grip (open only), title with its first note line and place link under it, tick on the right. */
function EntryRow({ item, accent, handle, online, onToggle, onEdit }: {
  item: ListItem; accent: string; handle?: React.ReactNode; online: boolean; onToggle: (on: boolean) => void; onEdit: () => void;
}) {
  const done = item.done_at != null;
  const place = placeOf(item);
  const firstLine = item.description?.split("\n").find((l) => l.trim());
  const note = firstLine ? plainText(firstLine).trim() : undefined;
  return (
    <div className={`flex items-center ${handle ? "-ml-9" : ""}`}>
      {handle}
      {/* The grip takes the left margin's place, so the title lines up with the page either way. */}
      <div className={`${handle ? "-mr-3" : "-mx-3"} flex min-h-16 min-w-0 flex-1 items-center rounded-xl px-3 hover:bg-hover`}>
        <div className="flex min-w-0 flex-1 flex-col py-2.5">
          <button type="button" onClick={onEdit} className="min-w-0 cursor-pointer text-left" aria-label={`Edit ${item.title}`}>
            <span className={`block truncate text-body-l ${done ? "text-muted line-through" : "text-ink"}`}>{item.title}</span>
            {note && <span className={`block truncate text-meta ${done ? "text-muted" : "text-text-strong"}`}>{note}</span>}
          </button>
          {place && (
            <a href={mapsUrl(place)} target="_blank" rel="noreferrer" title={`Open ${fullAddress(place)} in Google Maps`}
              className="self-start truncate text-meta underline underline-offset-2 hover:opacity-80"
              style={{ color: `color-mix(in srgb, var(--muted) 65%, ${accent})`, maxWidth: "100%" }}>
              {place.name}
            </a>
          )}
        </div>
        <TodoCheckbox checked={done} title={item.title} disabled={!online} disabledReason={OFFLINE_REASON} onChange={onToggle} />
      </div>
    </div>
  );
}

/** Add or edit an entry: title, place and description; delete (with undo) when editing. */
function EntryForm({ item, commitmentId, all, onClose }: { item: ListItem | null; commitmentId: string; all: ListItem[]; onClose: () => void }) {
  const qc = useQueryClient();
  const online = useOnline();
  const toast = useToast();
  const action = useAction();
  const [title, setTitle] = useState(item?.title ?? "");
  const [description, setDescription] = useState(item?.description ?? "");
  const [place, setPlace] = useState<Place | null>(item ? placeOf(item) : null);
  // Where a new pin starts looking: the latest place already on this list.
  const nearby = useMemo(() => {
    const placed = all.filter((i) => i.location_lat != null).sort((a, b) => b.updated_at - a.updated_at)[0];
    return placed ? placeOf(placed) : null;
  }, [all]);

  async function save() {
    if (!title.trim() || action.busy || !online) return;
    const ok = await action.run(() => saveListItem(qc, item, commitmentId, all, { title, description, place }));
    if (ok) onClose();
  }

  return (
    <form className="flex flex-col gap-5" onSubmit={(e) => { e.preventDefault(); save(); }}
      onKeyDown={(e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) { e.preventDefault(); save(); } }}>
      <Field label="Title" htmlFor="entry-title">
        <TextField id="entry-title" autoFocus value={title} onChange={(e) => setTitle(e.target.value)} placeholder="What's on the list" />
      </Field>
      <LocationField value={place} onChange={setPlace} nearby={nearby} />
      <DescriptionField id="entry-description" value={description} onChange={setDescription} onSave={save} />
      <ErrorText error={action.error} />
      <div className="flex items-center gap-2">
        {item && (
          <IconTile label={`Delete ${item.title}`} disabled={!online || action.busy} onClick={async () => {
            if (await action.run(() => deleteListItem(qc, item.id))) {
              onClose();
              toast({ message: `${item.title} deleted`, action: { label: "Undo", run: () => restoreListItem(qc, item.id) } });
            }
          }}>{Icons.trash}</IconTile>
        )}
        <span className="flex-1" />
        <Button variant="quiet" onClick={onClose}>Cancel</Button>
        <Button variant="primary" type="submit" title={online ? undefined : OFFLINE_REASON} disabled={!title.trim() || action.busy || !online}>
          {action.busy ? "Saving…" : item ? "Save" : "Add"}
        </Button>
      </div>
    </form>
  );
}

type Found = { state: "hidden" } | { state: "searching" } | { state: "failed" } | { state: "found"; places: Place[] };

/**
 * The location box, as on the phone: type for suggestions (Photon, OpenStreetMap) and pick one to
 * keep its address and position; text that matches nothing is kept as typed. Opening a saved place
 * doesn't search, and leaving it alone saves it unchanged.
 */
function LocationField({ value, onChange, nearby }: { value: Place | null; onChange: (p: Place | null) => void; nearby: Place | null }) {
  const [picking, setPicking] = useState(false);
  // What's being searched for; null until typed into.
  const [query, setQuery] = useState<string | null>(null);
  const [found, setFound] = useState<Found>({ state: "hidden" });
  const [active, setActive] = useState(-1);
  const shown = value ? fullAddress(value) : "";
  const q = query?.trim() ?? "";
  const searchable = q.length >= MIN_QUERY;

  useEffect(() => {
    if (!searchable) return;
    const abort = new AbortController();
    const t = setTimeout(() => {
      setFound((f) => (f.state === "found" ? f : { state: "searching" }));
      suggestPlaces(q, abort.signal)
        .then((places) => { setFound({ state: "found", places }); setActive(-1); })
        .catch(() => { if (!abort.signal.aborted) setFound({ state: "failed" }); });
    }, 350);
    return () => { abort.abort(); clearTimeout(t); };
  }, [q, searchable]);

  const visible: Found = searchable ? found : { state: "hidden" };
  const places = visible.state === "found" ? visible.places : [];
  const pick = (p: Place) => { onChange(p); setQuery(null); setFound({ state: "hidden" }); setActive(-1); };

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor="entry-location" className="text-meta text-muted">Location</label>
      <input id="entry-location" value={shown} placeholder="Search for a place" autoComplete="off"
        role="combobox" aria-expanded={places.length > 0} aria-controls="entry-location-list" aria-autocomplete="list"
        aria-activedescendant={active >= 0 ? `entry-place-${active}` : undefined}
        onChange={(e) => { const text = e.target.value; onChange(text ? { name: text, address: null, lat: null, lng: null } : null); setQuery(text); }}
        onKeyDown={(e) => {
          if (!places.length) return;
          if (e.key === "ArrowDown") { e.preventDefault(); setActive((a) => Math.min(places.length - 1, a + 1)); }
          else if (e.key === "ArrowUp") { e.preventDefault(); setActive((a) => Math.max(-1, a - 1)); }
          else if (e.key === "Enter" && active >= 0) { e.preventDefault(); pick(places[active]); }
          else if (e.key === "Escape") { e.preventDefault(); e.stopPropagation(); setFound({ state: "hidden" }); setQuery(null); }
        }}
        className={fieldClass} />
      {visible.state === "searching" && <p className="text-meta text-muted">Searching…</p>}
      {visible.state === "failed" && <p className="text-meta text-muted">Couldn&apos;t search. What you typed will be saved as it is.</p>}
      {visible.state === "found" && places.length === 0 && <p className="text-meta text-muted">No matches. What you typed will be saved as it is.</p>}
      {places.length > 0 && (
        <>
          <ul id="entry-location-list" role="listbox" aria-label="Suggestions" className="max-h-56 overflow-y-auto rounded-xl bg-fill">
            {places.map((p, i) => (
              <li key={`${p.name}-${p.address}-${i}`} id={`entry-place-${i}`} role="option" aria-selected={i === active}
                onMouseDown={(e) => e.preventDefault()} onClick={() => pick(p)}
                className={`flex min-h-12 cursor-pointer flex-col justify-center px-3.5 py-2 ${i === active ? "bg-hover" : "hover:bg-hover"}`}>
                <span className="truncate text-body text-ink">{p.name}</span>
                {p.address && <span className="line-clamp-2 text-meta text-muted">{p.address}</span>}
              </li>
            ))}
          </ul>
          <p className="text-micro text-muted">Suggestions from Photon, © OpenStreetMap contributors</p>
        </>
      )}
      {value?.lat != null && value.lng != null && <PlacePreview lat={value.lat} lng={value.lng} onClick={() => setPicking(true)} />}
      <div className="-ml-3 flex flex-wrap gap-1">
        <button type="button" onClick={() => setPicking(true)} className="cursor-pointer rounded-xl px-3 py-2 text-body text-muted hover:bg-hover hover:text-ink">
          {value?.lat != null ? "Move pin" : "Pick on map"}
        </button>
        {value && value.name.trim() && (
          <a href={mapsUrl(value)} target="_blank" rel="noreferrer" className="rounded-xl px-3 py-2 text-body text-muted hover:bg-hover hover:text-ink">
            Open in Google Maps
          </a>
        )}
      </div>
      <PlacePicker open={picking} initial={value} nearby={nearby} onClose={() => setPicking(false)}
        onPick={(p) => { onChange(p); setQuery(null); setFound({ state: "hidden" }); setPicking(false); }} />
    </div>
  );
}
