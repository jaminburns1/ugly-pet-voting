const Koa = require('koa');
const Router = require('@koa/router');
const { bodyParser } = require('@koa/bodyparser');
const multer = require('@koa/multer');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const db = require('./database');
const auth = require('./auth');

const app = new Koa();
const router = new Router();

// Create uploads folder
const uploadFolder = path.join(__dirname, 'uploads');

fs.mkdirSync(uploadFolder, { recursive: true });

// Photo upload settings
const upload = multer({
    storage: multer.memoryStorage(),
    limits: {
        fileSize: 5 * 1024 * 1024,
        files: 1
    }
});

// Error handling
app.use(async (ctx, next) => {
    try {
        await next();

        if (ctx.status >= 400 &&
            (!ctx.body || typeof ctx.body === 'string')) {
            ctx.body = { error: 'Request failed.' };
        }
    } catch (err) {
        if (err.name === 'MulterError') {
            ctx.status = 400;
            ctx.body = {
                error: 'Invalid photo or photo too large.'
            };
        } else if (err.status >= 400 && err.status < 500) {
            ctx.status = err.status === 413 ? 400 : err.status;
            ctx.body = { error: 'Invalid request.' };
        } else {
            ctx.status = 500;
            ctx.body = { error: 'Server error.' };
            console.log(err);
        }
    }
});

// Authentication middleware
app.use(async (ctx, next) => {
    if (
        (ctx.method === 'POST' &&
        (ctx.path === '/api/auth/register' ||
         ctx.path === '/api/auth/login')) ||
        (ctx.method === 'GET' &&
         ctx.path.startsWith('/uploads/'))
    ) {
        await next();
    } else {
        await auth.requireAuth(ctx, next);
    }
});

app.use(bodyParser());

// Database helpers
function get(sql, params) {
    return new Promise((resolve, reject) => {
        db.get(sql, params, (err, row) => {
            if (err) reject(err);
            else resolve(row);
        });
    });
}

function run(sql, params) {
    return new Promise((resolve, reject) => {
        db.run(sql, params, function(err) {
            if (err) reject(err);
            else resolve(this.lastID);
        });
    });
}

function all(sql, params) {
    return new Promise((resolve, reject) => {
        db.all(sql, params, (err, rows) => {
            if (err) reject(err);
            else resolve(rows);
        });
    });
}

// Format pet information
function formatPet(row) {
    return {
        id: row.id,
        name: row.name,
        imageUrl: row.image_path,
        owner: {
            id: row.owner_id,
            username: row.username
        },
        voteCount: row.voteCount,
        createdAt: row.created_at
    };
}

// Get one pet
async function getPet(id) {
    const row = await get(`
        SELECT pets.*, users.username,
        COUNT(votes.id) AS voteCount
        FROM pets
        JOIN users ON pets.owner_id = users.id
        LEFT JOIN votes ON pets.id = votes.pet_id
        WHERE pets.id = ?
        GROUP BY pets.id
    `, [id]);

    return row ? formatPet(row) : null;
}

// Registration
router.post('/api/auth/register', async (ctx) => {

    const { username, password } = ctx.request.body || {};

    if (typeof username !== 'string' ||
        typeof password !== 'string' ||
        username.trim().length < 3 ||
        password.length < 6 ||
        Buffer.byteLength(password, 'utf8') > 72) {

        ctx.status = 400;
        ctx.body = { error: 'Invalid username or password.' };
        return;
    }

    const name = username.trim();

    const existing = await get(
        'SELECT id FROM users WHERE username = ?',
        [name]
    );

    if (existing) {
        ctx.status = 409;
        ctx.body = { error: 'That username is already taken.' };
        return;
    }

    const hash = await auth.hashPassword(password);

    let id;

    try {
        id = await run(
            'INSERT INTO users (username, password_hash) VALUES (?, ?)',
            [name, hash]
        );
    } catch (err) {
        if (err.code !== 'SQLITE_CONSTRAINT') throw err;

        ctx.status = 409;
        ctx.body = { error: 'That username is already taken.' };
        return;
    }

    const user = { id, username: name };

    ctx.status = 201;
    ctx.body = {
        token: auth.createToken(user),
        user: user
    };
});

// Login
router.post('/api/auth/login', async (ctx) => {

    const { username, password } = ctx.request.body || {};

    if (typeof username !== 'string' ||
        typeof password !== 'string' ||
        Buffer.byteLength(password, 'utf8') > 72) {

        ctx.status = 401;
        ctx.body = { error: 'Incorrect username or password.' };
        return;
    }

    const account = await get(
        'SELECT * FROM users WHERE username = ?',
        [username.trim()]
    );

    if (!account ||
        !(await auth.checkPassword(password, account.password_hash))) {

        ctx.status = 401;
        ctx.body = { error: 'Incorrect username or password.' };
        return;
    }

    const user = {
        id: account.id,
        username: account.username
    };

    ctx.body = {
        token: auth.createToken(user),
        user: user
    };
});

// Pet feed
router.get('/api/pets', async (ctx) => {

    const rows = await all(`
        SELECT pets.*, users.username,
        COUNT(votes.id) AS voteCount
        FROM pets
        JOIN users ON pets.owner_id = users.id
        LEFT JOIN votes ON pets.id = votes.pet_id
        GROUP BY pets.id
        ORDER BY pets.created_at DESC, pets.id DESC
    `, []);

    ctx.body = {
        items: rows.map(formatPet)
    };
});

// Check photo type
function photoExtension(file) {
    const data = file.buffer;

    if (file.mimetype === 'image/jpeg' &&
        data.subarray(0, 3).toString('hex') === 'ffd8ff') {
        return '.jpg';
    }

    if (file.mimetype === 'image/png' &&
        data.subarray(0, 8).toString('hex') ===
        '89504e470d0a1a0a') {
        return '.png';
    }

    if (file.mimetype === 'image/webp' &&
        data.toString('ascii', 0, 4) === 'RIFF' &&
        data.toString('ascii', 8, 12) === 'WEBP') {
        return '.webp';
    }

    return null;
}

// Add a pet
router.post('/api/pets', upload.single('photo'), async (ctx) => {

    const { name } = ctx.request.body || {};
    const photo = ctx.file;

    if (typeof name !== 'string' ||
        name.trim().length === 0 ||
        name.trim().length > 100 ||
        !photo) {

        ctx.status = 400;
        ctx.body = { error: 'A valid name and photo are required.' };
        return;
    }

    const extension = photoExtension(photo);

    if (!extension) {
        ctx.status = 400;
        ctx.body = { error: 'Please upload a JPG, PNG or WebP photo.' };
        return;
    }

    const filename = crypto.randomUUID() + extension;
    const filePath = path.join(uploadFolder, filename);
    const imageUrl = '/uploads/' + filename;

    await fs.promises.writeFile(filePath, photo.buffer);

    let id;

    try {
        id = await run(`
            INSERT INTO pets
            (name, image_path, owner_id, created_at)
            VALUES (?, ?, ?, ?)
        `, [
            name.trim(),
            imageUrl,
            ctx.state.user.id,
            new Date().toISOString()
        ]);
    } catch (err) {
        await fs.promises.unlink(filePath).catch(() => {});
        throw err;
    }

    ctx.status = 201;
    ctx.body = await getPet(id);
});

// Vote on a pet
router.put('/api/pets/:id/vote', async (ctx) => {

    const id = Number(ctx.params.id);
    const userId = ctx.state.user.id;

    if (!Number.isSafeInteger(id) || id < 1) {
        ctx.status = 404;
        ctx.body = { error: 'Pet not found.' };
        return;
    }

    const pet = await getPet(id);

    if (!pet) {
        ctx.status = 404;
        ctx.body = { error: 'Pet not found.' };
        return;
    }

    await run(`
        INSERT INTO votes (user_id, pet_id)
        VALUES (?, ?)
        ON CONFLICT(user_id, pet_id) DO NOTHING
    `, [userId, id]);

    ctx.body = await getPet(id);
});

// Leaderboard
router.get('/api/leaderboard', async (ctx) => {

    const rows = await all(`
        SELECT pets.*, users.username,
        COUNT(votes.id) AS voteCount
        FROM pets
        JOIN users ON pets.owner_id = users.id
        LEFT JOIN votes ON pets.id = votes.pet_id
        GROUP BY pets.id
        ORDER BY voteCount DESC, pets.created_at ASC,
        pets.id ASC
        LIMIT 10
    `, []);

    ctx.body = {
        items: rows.map(formatPet)
    };
});

// Display uploaded photos
router.get('/uploads/:filename', async (ctx) => {

    const filename = ctx.params.filename;

    if (!/^[a-f0-9-]{36}\.(jpg|png|webp)$/.test(filename)) {
        ctx.status = 404;
        ctx.body = { error: 'Photo not found.' };
        return;
    }

    const filePath = path.join(uploadFolder, filename);

    try {
        const data = await fs.promises.readFile(filePath);
        ctx.type = path.extname(filename);
        ctx.body = data;
    } catch (err) {
        if (err.code !== 'ENOENT') throw err;

        ctx.status = 404;
        ctx.body = { error: 'Photo not found.' };
    }
});

// Connect routes
app.use(router.routes());
app.use(router.allowedMethods());

// Start server
app.listen(3000, () => {
    console.log('Server running on port 3000');
});