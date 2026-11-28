create extension if not exists pgcrypto with schema extensions;

create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  email text not null,
  name text not null default 'User',
  wallet_id text unique not null,
  balance numeric(12,2) not null default 0 check (balance >= 0),
  has_pin boolean not null default false,
  created_at timestamptz not null default now()
);

create table public.pins (
  user_id uuid primary key references auth.users(id) on delete cascade,
  pin_hash text not null,
  failed int not null default 0,
  locked_until timestamptz
);

create table public.transactions (
  id bigint generated always as identity primary key,
  sender_id uuid references auth.users(id),
  receiver_id uuid references auth.users(id),
  sender_name text,
  receiver_name text,
  sender_wallet text,
  receiver_wallet text,
  amount numeric(12,2) not null check (amount > 0),
  kind text not null check (kind in ('send','topup')),
  note text,
  created_at timestamptz not null default now()
);

create table public.app_config (key text primary key, value text);
insert into public.app_config values ('test_mode', 'true');

alter table public.profiles enable row level security;
alter table public.transactions enable row level security;
alter table public.pins enable row level security;
alter table public.app_config enable row level security;

create policy "own profile" on public.profiles for select using (auth.uid() = id);
create policy "own tx" on public.transactions for select
  using (auth.uid() = sender_id or auth.uid() = receiver_id);

-- App kabhi balance/PIN direct edit nahi kar sakta
revoke insert, update, delete on public.profiles, public.transactions from anon, authenticated;
revoke all on public.pins, public.app_config from anon, authenticated;

-- Naya user aate hi profile + 10 digit wallet ID
create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
declare w text;
begin
  loop
    w := lpad((floor(random() * 10000000000))::bigint::text, 10, '0');
    exit when not exists (select 1 from public.profiles where wallet_id = w);
  end loop;
  insert into public.profiles (id, email, name, wallet_id)
  values (new.id, new.email, split_part(new.email, '@', 1), w);
  return new;
end $$;

create trigger on_auth_user_created after insert on auth.users
for each row execute function public.handle_new_user();

-- Internal PIN check (5 galat PIN = 15 min lock)
create or replace function public._check_pin(p_uid uuid, p_pin text) returns text
language plpgsql security definer set search_path = public, extensions as $$
declare r public.pins%rowtype;
begin
  select * into r from public.pins where user_id = p_uid for update;
  if not found then return 'PIN set nahi hai'; end if;
  if r.locked_until is not null and r.locked_until > now() then
    return 'Bahut galat PIN. 15 minute baad try karo';
  end if;
  if p_pin is not null and r.pin_hash = crypt(p_pin, r.pin_hash) then
    update public.pins set failed = 0, locked_until = null where user_id = p_uid;
    return null;
  end if;
  update public.pins set
    failed = case when failed + 1 >= 5 then 0 else failed + 1 end,
    locked_until = case when failed + 1 >= 5 then now() + interval '15 minutes' else null end
  where user_id = p_uid;
  return 'Galat PIN';
end $$;

create or replace function public.set_pin(p_new text, p_old text default null) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare uid uuid := auth.uid(); err text;
begin
  if uid is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  if p_new !~ '^[0-9]{4}$' then
    return jsonb_build_object('ok', false, 'error', 'PIN 4 digit ka hona chahiye');
  end if;
  if exists (select 1 from public.pins where user_id = uid) then
    err := public._check_pin(uid, p_old);
    if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
    update public.pins set pin_hash = crypt(p_new, gen_salt('bf', 8)) where user_id = uid;
  else
    insert into public.pins (user_id, pin_hash) values (uid, crypt(p_new, gen_salt('bf', 8)));
  end if;
  update public.profiles set has_pin = true where id = uid;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.verify_pin(p_pin text) returns jsonb
language plpgsql security definer set search_path = public, extensions as $$
declare uid uuid := auth.uid(); err text;
begin
  if uid is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  err := public._check_pin(uid, p_pin);
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.lookup_wallet(p_wallet text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare n text;
begin
  if auth.uid() is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  select name into n from public.profiles where wallet_id = p_wallet;
  if n is null then return jsonb_build_object('ok', false, 'error', 'Wallet ID nahi mila'); end if;
  return jsonb_build_object('ok', true, 'name', n);
end $$;

create or replace function public.update_name(p_name text) returns jsonb
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  p_name := trim(p_name);
  if length(p_name) < 1 or length(p_name) > 30 then
    return jsonb_build_object('ok', false, 'error', 'Naam 1 se 30 letters ka rakho');
  end if;
  update public.profiles set name = p_name where id = auth.uid();
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.send_money(p_to_wallet text, p_amount numeric, p_note text, p_pin text)
returns jsonb language plpgsql security definer set search_path = public, extensions as $$
declare uid uuid := auth.uid(); s public.profiles; r public.profiles; err text;
begin
  if uid is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  if p_amount is null or p_amount <= 0 or p_amount > 100000 then
    return jsonb_build_object('ok', false, 'error', 'Amount galat hai (max 1,00,000)');
  end if;
  p_amount := round(p_amount, 2);
  err := public._check_pin(uid, p_pin);
  if err is not null then return jsonb_build_object('ok', false, 'error', err); end if;
  select * into r from public.profiles where wallet_id = p_to_wallet;
  if not found then return jsonb_build_object('ok', false, 'error', 'Wallet ID nahi mila'); end if;
  if r.id = uid then return jsonb_build_object('ok', false, 'error', 'Khud ko paisa nahi bhej sakte'); end if;

  perform 1 from public.profiles where id in (uid, r.id) order by id for update;
  select * into s from public.profiles where id = uid;
  if s.balance < p_amount then return jsonb_build_object('ok', false, 'error', 'Balance kam hai'); end if;

  update public.profiles set balance = balance - p_amount where id = uid;
  update public.profiles set balance = balance + p_amount where id = r.id;
  insert into public.transactions
    (sender_id, receiver_id, sender_name, receiver_name, sender_wallet, receiver_wallet, amount, kind, note)
  values (uid, r.id, s.name, r.name, s.wallet_id, r.wallet_id, p_amount, 'send', left(coalesce(p_note, ''), 60));
  return jsonb_build_object('ok', true);
end $$;

-- TEST MODE top-up. Real launch par app_config me test_mode = 'false' kar do
create or replace function public.topup_test(p_amount numeric) returns jsonb
language plpgsql security definer set search_path = public as $$
declare uid uuid := auth.uid(); p public.profiles;
begin
  if uid is null then return jsonb_build_object('ok', false, 'error', 'Login karo'); end if;
  if coalesce((select value from public.app_config where key = 'test_mode'), 'false') <> 'true' then
    return jsonb_build_object('ok', false, 'error', 'Test mode band hai');
  end if;
  if p_amount is null or p_amount <= 0 or p_amount > 5000 then
    return jsonb_build_object('ok', false, 'error', 'Test me max 5000 add ho sakta hai');
  end if;
  update public.profiles set balance = balance + round(p_amount, 2) where id = uid returning * into p;
  insert into public.transactions
    (sender_id, receiver_id, sender_name, receiver_name, sender_wallet, receiver_wallet, amount, kind, note)
  values (null, uid, 'Top-up', p.name, null, p.wallet_id, round(p_amount, 2), 'topup', 'Test top-up');
  return jsonb_build_object('ok', true);
end $$;

-- Permissions
revoke execute on function public._check_pin(uuid, text) from public, anon, authenticated;
revoke execute on function public.set_pin(text, text) from public, anon;
revoke execute on function public.verify_pin(text) from public, anon;
revoke execute on function public.lookup_wallet(text) from public, anon;
revoke execute on function public.update_name(text) from public, anon;
revoke execute on function public.send_money(text, numeric, text, text) from public, anon;
revoke execute on function public.topup_test(numeric) from public, anon;
grant execute on function public.set_pin(text, text) to authenticated;
grant execute on function public.verify_pin(text) to authenticated;
grant execute on function public.lookup_wallet(text) to authenticated;
grant execute on function public.update_name(text) to authenticated;
grant execute on function public.send_money(text, numeric, text, text) to authenticated;
grant execute on function public.topup_test(numeric) to authenticated;
