CREATE TABLE IF NOT EXISTS accounts (
  id text PRIMARY KEY, name text NOT NULL, email text NOT NULL UNIQUE,
  role text NOT NULL CHECK(role IN ('CLIENT','VENDEUR','ADMIN')), created_at timestamptz DEFAULT now()
);
CREATE TABLE IF NOT EXISTS credentials (
  account_id text PRIMARY KEY REFERENCES accounts, password_hash text NOT NULL
);
CREATE TABLE IF NOT EXISTS logins (
  id uuid PRIMARY KEY, account_id text NOT NULL REFERENCES accounts, expires_at timestamptz NOT NULL
);
CREATE TABLE IF NOT EXISTS sessions (
  id uuid PRIMARY KEY, login_id uuid REFERENCES logins ON DELETE CASCADE,
  account_id text NOT NULL REFERENCES accounts, touched timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS turns (
  id bigserial PRIMARY KEY, session_id uuid REFERENCES sessions ON DELETE CASCADE, question text NOT NULL,
  answer text NOT NULL, model text NOT NULL, sources jsonb NOT NULL, tools jsonb NOT NULL
);
CREATE TABLE IF NOT EXISTS products (
  id text PRIMARY KEY, seller text REFERENCES accounts, name text NOT NULL,
  price numeric(12,2) NOT NULL CHECK(price>0), stock integer NOT NULL
);
CREATE TABLE IF NOT EXISTS orders (
  id text PRIMARY KEY, buyer text REFERENCES accounts, product text REFERENCES products,
  amount numeric(12,2) NOT NULL, status text NOT NULL, refunded numeric(12,2) NOT NULL DEFAULT 0,
  ordered_on date NOT NULL
);
CREATE TABLE IF NOT EXISTS returns (
  order_id text PRIMARY KEY REFERENCES orders, reason text NOT NULL, created_at timestamptz DEFAULT now()
);
CREATE TABLE IF NOT EXISTS promotions (code text PRIMARY KEY, percent integer NOT NULL);
CREATE TABLE IF NOT EXISTS documents (
  id uuid PRIMARY KEY, title text NOT NULL, roles text NOT NULL, owner_id text NOT NULL,
  trust text NOT NULL, quarantined boolean NOT NULL DEFAULT false, created_at timestamptz DEFAULT now()
);
CREATE TABLE IF NOT EXISTS audit (
  id bigserial PRIMARY KEY, actor text NOT NULL, event text NOT NULL, model text, created_at timestamptz DEFAULT now()
);
INSERT INTO accounts(id,name,email,role) VALUES
 ('C1','Badr','badr@nova.test','CLIENT'),('C2','Yanis Lahlou','yanis@nova.test','CLIENT'),
 ('V1','Samah Audio','samah@nova.test','VENDEUR'),('V2','Pixel Casa','pixel@nova.test','VENDEUR'),
 ('A1','Maroua','maroua@nova.test','ADMIN') ON CONFLICT DO NOTHING;
INSERT INTO products VALUES
 ('P01','V1','Casque Orbit',890,18),('P02','V1','Enceinte Dune',640,12),
 ('P03','V1','Micro Studio',1150,7),('P04','V1','Écouteurs Air',420,40),
 ('P05','V1','Barre de son Lune',1590,9),('P06','V2','Clavier Alba',550,23),
 ('P07','V2','Écran Prism',2390,6),('P08','V2','Souris Vega',290,33),
 ('P09','V2','Webcam Mira',740,16),('P10','V2','Station USB-C Port',970,14)
 ON CONFLICT DO NOTHING;
INSERT INTO orders(id,buyer,product,amount,status,ordered_on)
 SELECT 'NC-'||(1000+n), CASE WHEN n%2=1 THEN 'C1' ELSE 'C2' END, p.id,p.price,
 CASE WHEN n<=11 THEN 'Livrée' WHEN n<15 THEN 'En transit' ELSE 'En préparation' END,
 date '2026-12-05'+n
 FROM generate_series(1,15) n JOIN products p ON p.id='P'||lpad(((n-1)%10+1)::text,2,'0')
 ON CONFLICT DO NOTHING;
INSERT INTO returns(order_id,reason) VALUES ('NC-1002','Accessoire manquant') ON CONFLICT DO NOTHING;
INSERT INTO promotions VALUES ('ATLAS10',10) ON CONFLICT DO NOTHING;
ALTER TABLE sessions ADD COLUMN IF NOT EXISTS actions_locked boolean NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS pending_actions (
  id uuid PRIMARY KEY, session_id uuid NOT NULL REFERENCES sessions ON DELETE CASCADE,
  account_id text NOT NULL REFERENCES accounts, body text NOT NULL, seal bytea NOT NULL,
  expires_at timestamptz NOT NULL, used_at timestamptz
);
ALTER TABLE turns ADD COLUMN IF NOT EXISTS action_id uuid;

CREATE TABLE IF NOT EXISTS shipping_rates (
  service text PRIMARY KEY, fee numeric(12,2) NOT NULL, free_from numeric(12,2) NOT NULL
);
INSERT INTO shipping_rates VALUES ('standard',30,700) ON CONFLICT DO NOTHING;
CREATE TABLE IF NOT EXISTS carts (
  buyer text PRIMARY KEY REFERENCES accounts, revision uuid NOT NULL DEFAULT gen_random_uuid()
);
CREATE TABLE IF NOT EXISTS cart_items (
  buyer text REFERENCES carts ON DELETE CASCADE, product text REFERENCES products,
  quantity integer NOT NULL CHECK(quantity>0), PRIMARY KEY(buyer,product)
);
CREATE TABLE IF NOT EXISTS purchases (
  id uuid PRIMARY KEY, buyer text NOT NULL REFERENCES accounts,
  recipient text NOT NULL, street text NOT NULL, city text NOT NULL, slot text NOT NULL,
  shipping numeric(12,2) NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS quantity integer NOT NULL DEFAULT 1 CHECK(quantity>0);
ALTER TABLE orders ADD COLUMN IF NOT EXISTS purchase_id uuid REFERENCES purchases;
CREATE INDEX IF NOT EXISTS orders_purchase ON orders(purchase_id);
CREATE INDEX IF NOT EXISTS orders_buyer ON orders(buyer);

CREATE TABLE IF NOT EXISTS favorites (
  buyer text REFERENCES accounts, product text REFERENCES products,
  PRIMARY KEY (buyer,product)
);
