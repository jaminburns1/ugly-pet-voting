const bcrypt = require('bcrypt');
const jwt = require('jsonwebtoken');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

// Create and save a permanent secret
const secretFile = path.join(__dirname, 'jwt-secret.txt');

if (!fs.existsSync(secretFile)) {
    fs.writeFileSync(
        secretFile,
        crypto.randomBytes(32).toString('hex')
    );
}

const SECRET = fs.readFileSync(secretFile, 'utf8');

// Hash password
async function hashPassword(password) {
    return await bcrypt.hash(password, 10);
}

// Check password
async function checkPassword(password, hash) {
    return await bcrypt.compare(password, hash);
}

// Create token
function createToken(user) {
    return jwt.sign(
        { id: user.id, username: user.username },
        SECRET,
        { expiresIn: '7d' }
    );
}

// Protect routes
async function requireAuth(ctx, next) {
    const header = ctx.headers.authorization;

    if (!header || !header.startsWith('Bearer ')) {
        ctx.status = 401;
        ctx.body = { error: 'Please sign in.' };
        return;
    }

    try {
        const token = header.substring(7);
        ctx.state.user = jwt.verify(token, SECRET);
    } catch (error) {
        ctx.status = 401;
        ctx.body = { error: 'Invalid or expired token.' };
        return;
    }

    await next();
}

module.exports = {
    hashPassword,
    checkPassword,
    createToken,
    requireAuth
};