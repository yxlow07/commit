-- Migration 0007: an optional description (notes) on todos.
-- Apply before installing an app build or deploying a site that writes it: both send the column
-- on every todo they save, and Supabase rejects a column it doesn't know.

ALTER TABLE public.todos ADD COLUMN IF NOT EXISTS description text;
