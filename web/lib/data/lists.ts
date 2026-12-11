"use client";

import type { QueryClient } from "@tanstack/react-query";
import { supabase } from "./supabase";
import { putRow } from "./store";
import type { ListItem } from "@/lib/domain/types";
import type { Place } from "@/lib/domain/places";

/**
 * Lists on the web: same rows and rules as the phone (ListRepository). The server stamps user_id
 * and updated_at; each write patches the cache with the row it returns.
 */

async function write(qc: QueryClient, id: string, changes: Partial<ListItem>): Promise<ListItem> {
  const { data, error } = await supabase.from("list_items").update(changes as never).eq("id", id).select().single();
  if (error) throw error;
  putRow(qc, "list_items", data as ListItem);
  return data as ListItem;
}

export const placeOf = (item: ListItem): Place | null =>
  item.location_name ? { name: item.location_name, address: item.location_address, lat: item.location_lat, lng: item.location_lng } : null;

/**
 * Adds an entry at the end of the list ([item] null) or updates one. The place is saved exactly as
 * given, so an untouched place keeps the phone's hand-pinned marker.
 */
export async function saveListItem(
  qc: QueryClient, item: ListItem | null, commitmentId: string, others: ListItem[],
  input: { title: string; description: string; place: Place | null },
): Promise<ListItem> {
  const where = input.place && input.place.name.trim() ? input.place : null;
  const fields = {
    title: input.title.trim(),
    description: input.description.trim() || null,
    location_name: where ? where.name.trim() : null,
    location_address: where?.address ?? null,
    location_lat: where?.lat ?? null,
    location_lng: where?.lng ?? null,
  };
  if (item) return write(qc, item.id, fields);
  const mine = others.filter((o) => o.commitment_id === commitmentId);
  const row = {
    id: crypto.randomUUID(), commitment_id: commitmentId, done_at: null, deleted: 0,
    sort_order: Math.max(-1, ...mine.map((o) => o.sort_order)) + 1, ...fields,
  };
  const { data, error } = await supabase.from("list_items").insert(row as never).select().single();
  if (error) throw error;
  putRow(qc, "list_items", data as ListItem);
  return data as ListItem;
}

export const setListItemDone = (qc: QueryClient, id: string, done: boolean) => write(qc, id, { done_at: done ? Date.now() : null });
export const deleteListItem = (qc: QueryClient, id: string) => write(qc, id, { deleted: 1 });
export const restoreListItem = (qc: QueryClient, id: string) => write(qc, id, { deleted: 0 });

/** Saves [ids] as the new order of those entries, reusing the positions they held between them (as the phone does). */
export async function reorderListItems(qc: QueryClient, items: ListItem[], ids: string[]) {
  const byId = new Map(items.map((i) => [i.id, i]));
  const moved = ids.map((id) => byId.get(id)).filter((i): i is ListItem => i != null);
  const slots = moved.map((i) => i.sort_order).sort((a, b) => a - b);
  await Promise.all(moved.map((item, k) => (item.sort_order === slots[k] ? null : write(qc, item.id, { sort_order: slots[k] }))));
}
