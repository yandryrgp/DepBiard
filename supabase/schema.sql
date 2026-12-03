-- =====================================================================
-- DeptBoard — Esquema SQL, RLS, Funciones Atómicas y Storage
-- Para Supabase Autohospedado (PostgreSQL 15+)
-- =====================================================================

-- 1. Tablas principales ------------------------------------------------

CREATE TABLE IF NOT EXISTS public.usuarios (
    uid uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    username text UNIQUE NOT NULL CHECK (username ~ '^[a-z0-9_]{3,20}$'),
    rol text NOT NULL CHECK (rol IN ('ADMIN', 'EDITOR', 'MIEMBRO')),
    fecha_alta bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint),
    activo boolean NOT NULL DEFAULT true,
    nombre_visible text,
    foto_url text,
    push_token text
);

CREATE TABLE IF NOT EXISTS public.perfiles_publicos (
    uid uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    username text UNIQUE NOT NULL,
    nombre_visible text,
    foto_url text,
    rol text NOT NULL CHECK (rol IN ('ADMIN', 'EDITOR', 'MIEMBRO'))
);

CREATE TABLE IF NOT EXISTS public.invitaciones (
    codigo text PRIMARY KEY CHECK (codigo ~ '^DEPT-[A-Z0-9]{6}$'),
    creada_por uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    usada boolean NOT NULL DEFAULT false,
    rol_asignado text NOT NULL CHECK (rol_asignado IN ('ADMIN', 'EDITOR', 'MIEMBRO')),
    creada_en bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint)
);

CREATE TABLE IF NOT EXISTS public.publicaciones (
    id text PRIMARY KEY,
    autor_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    titulo text NOT NULL,
    texto text NOT NULL,
    tipo text NOT NULL CHECK (tipo IN ('TEXTO', 'FOTO', 'DOCUMENTO', 'ENLACE')),
    url text,
    categoria text NOT NULL CHECK (categoria IN ('OFICIAL', 'AVISO', 'ENLACE', 'DOCUMENTACION')),
    fecha_millis bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint),
    destacada boolean NOT NULL DEFAULT false
);

CREATE INDEX IF NOT EXISTS idx_publicaciones_destacada_fecha
    ON public.publicaciones (destacada DESC, fecha_millis DESC);

CREATE INDEX IF NOT EXISTS idx_publicaciones_categoria_fecha
    ON public.publicaciones (categoria, fecha_millis DESC);

CREATE TABLE IF NOT EXISTS public.comentarios (
    id text PRIMARY KEY,
    publicacion_id text NOT NULL REFERENCES public.publicaciones(id) ON DELETE CASCADE,
    autor_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    texto text NOT NULL,
    fecha_millis bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint)
);

CREATE INDEX IF NOT EXISTS idx_comentarios_publicacion_fecha
    ON public.comentarios (publicacion_id, fecha_millis ASC);

CREATE TABLE IF NOT EXISTS public.chats (
    id text PRIMARY KEY,
    nombre text NOT NULL,
    tipo text NOT NULL CHECK (tipo IN ('GENERAL', 'EQUIPO', 'COMUNIDAD')),
    miembros uuid[] NOT NULL DEFAULT '{}',
    comunidad_id text,
    creador_id uuid REFERENCES auth.users(id),
    ultimo_mensaje_texto text,
    ultimo_mensaje_millis bigint NOT NULL DEFAULT 0,
    ultimo_mensaje_autor_id uuid
);

-- Compatibilidad con instalaciones existentes: identifica al creador de chats/canales nuevos.
ALTER TABLE public.chats
    ADD COLUMN IF NOT EXISTS creador_id uuid REFERENCES auth.users(id);

CREATE TABLE IF NOT EXISTS public.mensajes_chat (
    id text PRIMARY KEY,
    chat_id text NOT NULL REFERENCES public.chats(id) ON DELETE CASCADE,
    autor_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    texto text NOT NULL DEFAULT '',
    tipo text NOT NULL CHECK (tipo IN ('TEXTO', 'IMAGEN')),
    url text,
    fecha_millis bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint)
);

CREATE INDEX IF NOT EXISTS idx_mensajes_chat_fecha
    ON public.mensajes_chat (chat_id, fecha_millis ASC);

CREATE TABLE IF NOT EXISTS public.historias (
    id text PRIMARY KEY,
    autor_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    tipo text NOT NULL CHECK (tipo IN ('TEXTO', 'IMAGEN')),
    texto text NOT NULL DEFAULT '',
    imagen_url text,
    color_fondo_argb bigint NOT NULL DEFAULT 4278222953,
    fecha_millis bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint),
    expira_millis bigint NOT NULL,
    vista_por_uids uuid[] NOT NULL DEFAULT '{}'
);

CREATE INDEX IF NOT EXISTS idx_historias_expira
    ON public.historias (expira_millis DESC);

CREATE TABLE IF NOT EXISTS public.comunidades (
    id text PRIMARY KEY,
    nombre text NOT NULL,
    descripcion text NOT NULL DEFAULT '',
    creador_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    canal_avisos_id text NOT NULL,
    grupos_ids text[] NOT NULL DEFAULT '{}',
    miembros uuid[] NOT NULL DEFAULT '{}',
    fecha_millis bigint NOT NULL DEFAULT ((extract(epoch FROM now()) * 1000)::bigint)
);

-- Recupera el propietario de los canales de avisos ya existentes.
UPDATE public.chats AS c
SET creador_id = co.creador_id
FROM public.comunidades AS co
WHERE c.comunidad_id = co.id
  AND c.tipo = 'COMUNIDAD'
  AND c.creador_id IS NULL;

-- 2. Funciones auxiliares de seguridad -------------------------------

CREATE OR REPLACE FUNCTION public.es_usuario_activo()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.usuarios u
        WHERE u.uid = auth.uid() AND u.activo = true
    );
$$;

CREATE OR REPLACE FUNCTION public.rol_usuario_actual()
RETURNS text
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT u.rol
    FROM public.usuarios u
    WHERE u.uid = auth.uid()
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.es_admin()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.usuarios u
        WHERE u.uid = auth.uid()
          AND u.activo = true
          AND u.rol = 'ADMIN'
    );
$$;

CREATE OR REPLACE FUNCTION public.puede_publicar_muro()
RETURNS boolean
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.usuarios u
        WHERE u.uid = auth.uid()
          AND u.activo = true
          AND u.rol IN ('ADMIN', 'EDITOR')
    );
$$;

-- 3. Triggers de integridad -------------------------------------------

CREATE OR REPLACE FUNCTION public.sync_perfil_publico()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    INSERT INTO public.perfiles_publicos (uid, username, nombre_visible, foto_url, rol)
    VALUES (NEW.uid, NEW.username, NEW.nombre_visible, NEW.foto_url, NEW.rol)
    ON CONFLICT (uid) DO UPDATE SET
        username = EXCLUDED.username,
        nombre_visible = EXCLUDED.nombre_visible,
        foto_url = EXCLUDED.foto_url,
        rol = EXCLUDED.rol;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_perfil_publico ON public.usuarios;
CREATE TRIGGER trg_sync_perfil_publico
    AFTER INSERT OR UPDATE ON public.usuarios
    FOR EACH ROW
    EXECUTE FUNCTION public.sync_perfil_publico();

CREATE OR REPLACE FUNCTION public.actualizar_ultimo_mensaje_chat()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_preview text;
BEGIN
    v_preview := CASE
        WHEN NEW.tipo = 'IMAGEN' AND coalesce(trim(NEW.texto), '') = '' THEN 'Foto'
        ELSE NEW.texto
    END;

    UPDATE public.chats
    SET ultimo_mensaje_texto = v_preview,
        ultimo_mensaje_millis = GREATEST(ultimo_mensaje_millis, NEW.fecha_millis),
        ultimo_mensaje_autor_id = NEW.autor_id
    WHERE id = NEW.chat_id;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_actualizar_ultimo_mensaje_chat ON public.mensajes_chat;
CREATE TRIGGER trg_actualizar_ultimo_mensaje_chat
    AFTER INSERT ON public.mensajes_chat
    FOR EACH ROW
    EXECUTE FUNCTION public.actualizar_ultimo_mensaje_chat();

-- 4. Funciones RPC atómicas (Registro cerrado, Bootstrap, Historias) --

CREATE OR REPLACE FUNCTION public.reclamar_invitacion(
    p_codigo text,
    p_username text
)
RETURNS public.usuarios
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_codigo text := upper(trim(coalesce(p_codigo, '')));
    v_username text := lower(trim(coalesce(p_username, '')));
    v_inv public.invitaciones%ROWTYPE;
    v_usuario public.usuarios%ROWTYPE;
    v_ahora bigint := (extract(epoch FROM now()) * 1000)::bigint;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'AUTENTICACION_REQUERIDA';
    END IF;

    IF v_username !~ '^[a-z0-9_]{3,20}$' THEN
        RAISE EXCEPTION 'USERNAME_INVALIDO';
    END IF;

    -- Si ya tiene cuenta creada, devolverla si corresponde al mismo username
    SELECT * INTO v_usuario FROM public.usuarios WHERE uid = v_uid;
    IF FOUND THEN
        RETURN v_usuario;
    END IF;

    IF EXISTS (SELECT 1 FROM public.usuarios WHERE username = v_username) THEN
        RAISE EXCEPTION 'USERNAME_EN_USO';
    END IF;

    SELECT * INTO v_inv
    FROM public.invitaciones
    WHERE codigo = v_codigo
    FOR UPDATE;

    IF NOT FOUND OR v_inv.usada THEN
        RAISE EXCEPTION 'INVITACION_INVALIDA';
    END IF;

    INSERT INTO public.usuarios (uid, username, rol, fecha_alta, activo)
    VALUES (v_uid, v_username, v_inv.rol_asignado, v_ahora, true)
    RETURNING * INTO v_usuario;

    UPDATE public.invitaciones
    SET usada = true
    WHERE codigo = v_codigo;

    -- Incorporar automáticamente al chat general y comunidad principal si existen
    UPDATE public.chats
    SET miembros = array_append(miembros, v_uid)
    WHERE id = 'general' AND NOT (v_uid = ANY(miembros));

    UPDATE public.comunidades
    SET miembros = array_append(miembros, v_uid)
    WHERE id = 'deptboard_general' AND NOT (v_uid = ANY(miembros));

    RETURN v_usuario;
END;
$$;

CREATE OR REPLACE FUNCTION public.bootstrap_admin_inicial(
    p_username text,
    p_nombre_visible text DEFAULT 'Yandry'
)
RETURNS public.usuarios
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_username text := lower(trim(coalesce(p_username, '')));
    v_email text := lower(coalesce(auth.jwt() ->> 'email', ''));
    v_usuario public.usuarios%ROWTYPE;
    v_ahora bigint := (extract(epoch FROM now()) * 1000)::bigint;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'AUTENTICACION_REQUERIDA';
    END IF;

    -- Si ya existe un registro con este uid, devolverlo
    SELECT * INTO v_usuario FROM public.usuarios WHERE uid = v_uid;
    IF FOUND THEN
        RETURN v_usuario;
    END IF;

    -- Solo el admin inicial 'yandry' puede ejecutar este bootstrap
    IF v_username <> 'yandry' AND v_email NOT LIKE '%yandry%' THEN
        RAISE EXCEPTION 'INVITACION_INVALIDA';
    END IF;

    -- Si ya existe un usuario 'yandry' con otro UID (por ejemplo recreado en Auth), actualizar su UID
    SELECT * INTO v_usuario FROM public.usuarios WHERE username = 'yandry';
    IF FOUND THEN
        UPDATE public.usuarios
        SET uid = v_uid,
            activo = true,
            rol = 'ADMIN',
            nombre_visible = coalesce(nullif(trim(p_nombre_visible), ''), v_usuario.nombre_visible, 'Yandry')
        WHERE username = 'yandry'
        RETURNING * INTO v_usuario;

        RETURN v_usuario;
    END IF;

    -- Crear nuevo registro de admin inicial
    INSERT INTO public.usuarios (uid, username, rol, fecha_alta, activo, nombre_visible)
    VALUES (v_uid, 'yandry', 'ADMIN', v_ahora, true, nullif(trim(p_nombre_visible), ''))
    RETURNING * INTO v_usuario;

    INSERT INTO public.chats (id, nombre, tipo, miembros, comunidad_id)
    VALUES ('general', 'Chat general del departamento', 'GENERAL', ARRAY[v_uid], 'deptboard_general')
    ON CONFLICT (id) DO UPDATE
    SET miembros = CASE
        WHEN NOT (v_uid = ANY(public.chats.miembros)) THEN array_append(public.chats.miembros, v_uid)
        ELSE public.chats.miembros
    END;

    INSERT INTO public.comunidades (id, nombre, descripcion, creador_id, canal_avisos_id, grupos_ids, miembros, fecha_millis)
    VALUES (
        'deptboard_general',
        'Departamento',
        'Espacio central de avisos y grupos del departamento',
        v_uid,
        'general',
        '{}',
        ARRAY[v_uid],
        v_ahora
    )
    ON CONFLICT (id) DO UPDATE
    SET miembros = CASE
        WHEN NOT (v_uid = ANY(public.comunidades.miembros)) THEN array_append(public.comunidades.miembros, v_uid)
        ELSE public.comunidades.miembros
    END;

    RETURN v_usuario;
END;
$$;

CREATE OR REPLACE FUNCTION public.registrar_vista_historia(p_historia_id text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
BEGIN
    IF NOT public.es_usuario_activo() THEN
        RAISE EXCEPTION 'SIN_PERMISO';
    END IF;

    UPDATE public.historias
    SET vista_por_uids = CASE
        WHEN NOT (v_uid = ANY(vista_por_uids)) THEN array_append(vista_por_uids, v_uid)
        ELSE vista_por_uids
    END
    WHERE id = p_historia_id;
END;
$$;

CREATE OR REPLACE FUNCTION public.agregar_grupo_comunidad(
    p_comunidad_id text,
    p_grupo_id text,
    p_miembros uuid[] DEFAULT '{}'
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid uuid := auth.uid();
BEGIN
    IF NOT public.es_usuario_activo() THEN
        RAISE EXCEPTION 'SIN_PERMISO';
    END IF;

    UPDATE public.comunidades c
    SET grupos_ids = CASE
            WHEN NOT (p_grupo_id = ANY(c.grupos_ids)) THEN array_append(c.grupos_ids, p_grupo_id)
            ELSE c.grupos_ids
        END,
        miembros = (
            SELECT COALESCE(array_agg(DISTINCT m), '{}')
            FROM unnest(c.miembros || COALESCE(p_miembros, '{}') || ARRAY[v_uid]) AS m
        )
    WHERE c.id = p_comunidad_id
      AND (c.creador_id = v_uid OR v_uid = ANY(c.miembros) OR public.es_admin());
END;
$$;

-- 5. Row Level Security (RLS) ------------------------------------------

ALTER TABLE public.usuarios ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.perfiles_publicos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.invitaciones ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.publicaciones ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.comentarios ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chats ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.mensajes_chat ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.historias ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.comunidades ENABLE ROW LEVEL SECURITY;

-- usuarios
DROP POLICY IF EXISTS usuarios_select ON public.usuarios;
CREATE POLICY usuarios_select ON public.usuarios
    FOR SELECT USING (auth.uid() = uid OR public.es_admin());

DROP POLICY IF EXISTS usuarios_update ON public.usuarios;
CREATE POLICY usuarios_update ON public.usuarios
    FOR UPDATE USING (public.es_admin() OR (auth.uid() = uid AND public.es_usuario_activo()))
    WITH CHECK (
        public.es_admin() OR (
            auth.uid() = uid
            AND public.es_usuario_activo()
            AND rol = (SELECT u.rol FROM public.usuarios u WHERE u.uid = auth.uid())
            AND activo = (SELECT u.activo FROM public.usuarios u WHERE u.uid = auth.uid())
            AND username = (SELECT u.username FROM public.usuarios u WHERE u.uid = auth.uid())
        )
    );

-- perfiles_publicos
DROP POLICY IF EXISTS perfiles_select ON public.perfiles_publicos;
CREATE POLICY perfiles_select ON public.perfiles_publicos
    FOR SELECT USING (auth.role() = 'authenticated' OR public.es_usuario_activo());

-- invitaciones (solo ADMIN gestiona e inspecciona; los registros usan RPC reclamar_invitacion)
DROP POLICY IF EXISTS invitaciones_admin_all ON public.invitaciones;
CREATE POLICY invitaciones_admin_all ON public.invitaciones
    FOR ALL USING (public.es_admin())
    WITH CHECK (public.es_admin());

-- publicaciones
DROP POLICY IF EXISTS publicaciones_select ON public.publicaciones;
CREATE POLICY publicaciones_select ON public.publicaciones
    FOR SELECT USING (public.es_usuario_activo());

DROP POLICY IF EXISTS publicaciones_insert ON public.publicaciones;
CREATE POLICY publicaciones_insert ON public.publicaciones
    FOR INSERT WITH CHECK (public.puede_publicar_muro() AND autor_id = auth.uid());

DROP POLICY IF EXISTS publicaciones_update ON public.publicaciones;
CREATE POLICY publicaciones_update ON public.publicaciones
    FOR UPDATE USING (public.es_admin())
    WITH CHECK (public.es_admin());

DROP POLICY IF EXISTS publicaciones_delete ON public.publicaciones;
CREATE POLICY publicaciones_delete ON public.publicaciones
    FOR DELETE USING (public.es_admin() OR (public.es_usuario_activo() AND autor_id = auth.uid()));

-- comentarios
DROP POLICY IF EXISTS comentarios_select ON public.comentarios;
CREATE POLICY comentarios_select ON public.comentarios
    FOR SELECT USING (public.es_usuario_activo());

DROP POLICY IF EXISTS comentarios_insert ON public.comentarios;
CREATE POLICY comentarios_insert ON public.comentarios
    FOR INSERT WITH CHECK (public.es_usuario_activo() AND autor_id = auth.uid());

DROP POLICY IF EXISTS comentarios_delete ON public.comentarios;
CREATE POLICY comentarios_delete ON public.comentarios
    FOR DELETE USING (public.es_admin() OR (public.es_usuario_activo() AND autor_id = auth.uid()));

-- chats
DROP POLICY IF EXISTS chats_select ON public.chats;
CREATE POLICY chats_select ON public.chats
    FOR SELECT USING (
        public.es_usuario_activo()
        AND (tipo = 'GENERAL' OR public.es_admin() OR auth.uid() = ANY(miembros))
    );

DROP POLICY IF EXISTS chats_insert ON public.chats;
CREATE POLICY chats_insert ON public.chats
    FOR INSERT WITH CHECK (
        public.es_usuario_activo()
        AND (tipo <> 'GENERAL' OR id = 'general')
        AND (tipo = 'GENERAL' OR creador_id = auth.uid())
        AND (public.es_admin() OR auth.uid() = ANY(miembros))
    );

DROP POLICY IF EXISTS chats_update ON public.chats;
CREATE POLICY chats_update ON public.chats
    FOR UPDATE USING (
        public.es_admin() OR (public.es_usuario_activo() AND (tipo = 'GENERAL' OR auth.uid() = ANY(miembros)))
    );

DROP POLICY IF EXISTS chats_delete ON public.chats;
CREATE POLICY chats_delete ON public.chats
    FOR DELETE USING (
        public.es_usuario_activo()
        AND creador_id = auth.uid()
        AND tipo IN ('EQUIPO', 'COMUNIDAD')
        AND id <> 'general'
    );

-- El creador es inmutable: un miembro no puede apropiarse de un chat para borrarlo.
CREATE OR REPLACE FUNCTION public.proteger_creador_chat()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = public
AS $proteger_creador$
BEGIN
    IF OLD.creador_id IS DISTINCT FROM NEW.creador_id THEN
        RAISE EXCEPTION 'EL_CREADOR_DEL_CHAT_NO_SE_PUEDE_CAMBIAR';
    END IF;
    RETURN NEW;
END;
$proteger_creador$;

DROP TRIGGER IF EXISTS trg_proteger_creador_chat ON public.chats;
CREATE TRIGGER trg_proteger_creador_chat
    BEFORE UPDATE OF creador_id ON public.chats
    FOR EACH ROW
    EXECUTE FUNCTION public.proteger_creador_chat();

-- mensajes_chat
DROP POLICY IF EXISTS mensajes_select ON public.mensajes_chat;
CREATE POLICY mensajes_select ON public.mensajes_chat
    FOR SELECT USING (
        public.es_usuario_activo() AND EXISTS (
            SELECT 1 FROM public.chats c
            WHERE c.id = chat_id
              AND (c.tipo = 'GENERAL' OR public.es_admin() OR auth.uid() = ANY(c.miembros))
        )
    );

DROP POLICY IF EXISTS mensajes_insert ON public.mensajes_chat;
CREATE POLICY mensajes_insert ON public.mensajes_chat
    FOR INSERT WITH CHECK (
        public.es_usuario_activo()
        AND autor_id = auth.uid()
        AND EXISTS (
            SELECT 1 FROM public.chats c
            WHERE c.id = chat_id
              AND (c.tipo = 'GENERAL' OR public.es_admin() OR auth.uid() = ANY(c.miembros))
        )
    );

DROP POLICY IF EXISTS mensajes_delete ON public.mensajes_chat;
CREATE POLICY mensajes_delete ON public.mensajes_chat
    FOR DELETE USING (
        public.es_admin()
        OR (
            public.es_usuario_activo()
            AND (
                autor_id = auth.uid()
                OR EXISTS (
                    SELECT 1
                    FROM public.chats c
                    WHERE c.id = mensajes_chat.chat_id
                      AND c.creador_id = auth.uid()
                )
            )
        )
    );

-- historias
DROP POLICY IF EXISTS historias_select ON public.historias;
CREATE POLICY historias_select ON public.historias
    FOR SELECT USING (public.es_usuario_activo());

DROP POLICY IF EXISTS historias_insert ON public.historias;
CREATE POLICY historias_insert ON public.historias
    FOR INSERT WITH CHECK (public.es_usuario_activo() AND autor_id = auth.uid());

DROP POLICY IF EXISTS historias_update ON public.historias;
CREATE POLICY historias_update ON public.historias
    FOR UPDATE USING (public.es_admin() OR (public.es_usuario_activo() AND autor_id = auth.uid()));

DROP POLICY IF EXISTS historias_delete ON public.historias;
CREATE POLICY historias_delete ON public.historias
    FOR DELETE USING (public.es_admin() OR (public.es_usuario_activo() AND autor_id = auth.uid()));

-- comunidades
DROP POLICY IF EXISTS comunidades_select ON public.comunidades;
CREATE POLICY comunidades_select ON public.comunidades
    FOR SELECT USING (
        public.es_usuario_activo()
        AND (id = 'deptboard_general' OR public.es_admin() OR auth.uid() = ANY(miembros))
    );

DROP POLICY IF EXISTS comunidades_insert ON public.comunidades;
CREATE POLICY comunidades_insert ON public.comunidades
    FOR INSERT WITH CHECK (public.es_usuario_activo() AND creador_id = auth.uid());

DROP POLICY IF EXISTS comunidades_update ON public.comunidades;
CREATE POLICY comunidades_update ON public.comunidades
    FOR UPDATE USING (
        public.es_admin() OR (public.es_usuario_activo() AND (creador_id = auth.uid() OR auth.uid() = ANY(miembros)))
    );

DROP POLICY IF EXISTS comunidades_delete ON public.comunidades;
CREATE POLICY comunidades_delete ON public.comunidades
    FOR DELETE USING (public.es_admin());

-- 6. Supabase Realtime -------------------------------------------------

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'usuarios',
        'perfiles_publicos',
        'invitaciones',
        'publicaciones',
        'comentarios',
        'chats',
        'mensajes_chat',
        'historias',
        'comunidades'
    ]
    LOOP
        BEGIN
            EXECUTE format('ALTER PUBLICATION supabase_realtime ADD TABLE public.%I', t);
        EXCEPTION
            WHEN duplicate_object THEN NULL;
        END;
    END LOOP;
END $$;

-- 7. Supabase Storage (Bucket deptboard) -------------------------------

INSERT INTO storage.buckets (id, name, public, file_size_limit)
VALUES ('deptboard', 'deptboard', true, 20971520)
ON CONFLICT (id) DO UPDATE SET
    public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit;

DROP POLICY IF EXISTS deptboard_storage_select ON storage.objects;
CREATE POLICY deptboard_storage_select ON storage.objects
    FOR SELECT USING (bucket_id = 'deptboard');

DROP POLICY IF EXISTS deptboard_storage_insert ON storage.objects;
CREATE POLICY deptboard_storage_insert ON storage.objects
    FOR INSERT WITH CHECK (
        bucket_id = 'deptboard'
        AND public.es_usuario_activo()
        AND (
            name NOT LIKE 'publicaciones/%'
            OR public.puede_publicar_muro()
        )
        AND (
            name NOT LIKE 'perfiles/%'
            OR name = 'perfiles/' || auth.uid()::text
            OR name = 'perfiles/' || auth.uid()::text || '.jpg'
            OR name LIKE 'perfiles/' || auth.uid()::text || '/%'
            OR public.es_admin()
        )
    );

DROP POLICY IF EXISTS deptboard_storage_update ON storage.objects;
CREATE POLICY deptboard_storage_update ON storage.objects
    FOR UPDATE USING (
        bucket_id = 'deptboard'
        AND public.es_usuario_activo()
        AND (
            name NOT LIKE 'publicaciones/%'
            OR public.puede_publicar_muro()
        )
        AND (
            name NOT LIKE 'perfiles/%'
            OR name = 'perfiles/' || auth.uid()::text
            OR name = 'perfiles/' || auth.uid()::text || '.jpg'
            OR name LIKE 'perfiles/' || auth.uid()::text || '/%'
            OR public.es_admin()
        )
    )
    WITH CHECK (
        bucket_id = 'deptboard'
        AND public.es_usuario_activo()
        AND (
            name NOT LIKE 'publicaciones/%'
            OR public.puede_publicar_muro()
        )
        AND (
            name NOT LIKE 'perfiles/%'
            OR name = 'perfiles/' || auth.uid()::text
            OR name = 'perfiles/' || auth.uid()::text || '.jpg'
            OR name LIKE 'perfiles/' || auth.uid()::text || '/%'
            OR public.es_admin()
        )
    );

DROP POLICY IF EXISTS deptboard_storage_delete ON storage.objects;
CREATE POLICY deptboard_storage_delete ON storage.objects
    FOR DELETE USING (
        bucket_id = 'deptboard'
        AND (public.es_admin() OR (public.es_usuario_activo() AND owner = auth.uid()))
    );

-- 8. Permisos de esquemas, tablas, secuencias y storage (CRÍTICO para PostgREST) ---

GRANT USAGE ON SCHEMA public TO anon, authenticated, service_role;
GRANT ALL ON ALL TABLES IN SCHEMA public TO anon, authenticated, service_role;
GRANT ALL ON ALL SEQUENCES IN SCHEMA public TO anon, authenticated, service_role;
GRANT ALL ON ALL ROUTINES IN SCHEMA public TO anon, authenticated, service_role;

ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON SEQUENCES TO anon, authenticated, service_role;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON ROUTINES TO anon, authenticated, service_role;

GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE
    public.usuarios,
    public.perfiles_publicos,
    public.invitaciones,
    public.publicaciones,
    public.comentarios,
    public.chats,
    public.mensajes_chat,
    public.historias,
    public.comunidades
TO anon, authenticated, service_role;

GRANT USAGE ON SCHEMA storage TO anon, authenticated, service_role;
GRANT ALL ON TABLE storage.objects TO anon, authenticated, service_role;
GRANT ALL ON TABLE storage.buckets TO anon, authenticated, service_role;
