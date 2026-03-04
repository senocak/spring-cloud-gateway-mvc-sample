import jsonServer, { JsonServerRouter } from 'json-server'
import { Request, Response, NextFunction } from 'express'
import jwt from 'jsonwebtoken'
import bcrypt from 'bcrypt'
import dotenv from 'dotenv'
import path from 'path'

dotenv.config()

const PORT: number = parseInt(process.env.PORT || '3000', 10)
const SECRET_KEY: string = process.env.SECRET_KEY || 'your-secret-key-here'

// Define the database structure
interface DBStructure {
  users: User[]
}

// Create JSON Server
const server = jsonServer.create()
const router: JsonServerRouter<DBStructure> = jsonServer.router<DBStructure>(path.join('db.json'))
const middlewares = jsonServer.defaults()// Get the db object from router
const db = router.db

// Define user interface
interface User {
  id: number
  email: string
  password: string
  createdAt: string
}

// Simulated database (in production, use MongoDB/PostgreSQL/etc.)
const usersDB: {
  users: User[]
  setUsers: (data: User[]) => void
} = {
  users: db.getState().users || [],
  setUsers: function (data: User[]): void {
    this.users = data
    db.setState({ ...db.getState(), users: data })
    db.write()
  }
}

// Middleware
server.use(jsonServer.bodyParser)
server.use((req: Request, res: Response, next: NextFunction): void => {
  const start: number = Date.now()
  res.on('finish', (): void => {
    console.log(JSON.stringify({
      time: new Date().toISOString(),
      method: req.method,
      url: req.originalUrl,
      status: res.statusCode,
      durationMs: Date.now() - start,
      user: (req as any).user?.email ?? null,
      body: req.body
    }))
  })
  next()
})
server.use(middlewares)

// Add this before server.use(router)
server.get('/ise', (req: Request, res: Response): void => {
  res.status(500).json({
    message: 'This is a custom GET route with 500 status',
    timestamp: new Date().toISOString()
  })
})

// Utility functions
const createToken = (payload: { id: number; email: string }): string => {
  return jwt.sign(payload, SECRET_KEY, { expiresIn: '1h' })
}

const verifyToken = (token: string): { id: number; email: string } | null => {
  try {
    return jwt.verify(token, SECRET_KEY) as { id: number; email: string }
  } catch (error) {
    return null
  }
}

// Extend Request type to include user property
interface AuthRequest extends Request {
  user?: {
    id: number
    email: string
  }
}

// Authentication middleware
const authMiddleware = (req: AuthRequest, res: Response, next: NextFunction): void => {
  const publicRoutes: string[] = ['/login', '/register', '/health']
  if (publicRoutes.includes(req.path)) {
    return next()
  }
  const authHeader: string | undefined = req.headers['authorization']
  if (!authHeader) {
    res.status(401).json({ error: 'Authentication required' })
    return
  }
  const token: string = authHeader.split(' ')[1]
  const decoded: { id: number; email: string } | null = verifyToken(token)
  if (!decoded) {
    res.status(401).json({ error: 'Invalid or expired token' })
    return
  }
  req.user = decoded
  next()
}

server.get('/health', (req: Request, res: Response): void => {
  res.json({ status: 'OK', timestamp: new Date().toISOString() })
})

// Register
server.post('/register', async (req: Request, res: Response): Promise<void> => {
  try {
    const { password, email } = req.body
    if (!password || !email) {
      res.status(400).json({ error: 'All fields are required' })
      return
    }
    const existingUser = db.get('users').find({ email }).value()
    if (existingUser) {
      res.status(400).json({ error: 'Email already exists' })
      return
    }
    const hashedPassword: string = await bcrypt.hash(password, 10)
    const user: User = {
      id: Math.random() * 10_000_000,
      email,
      password: hashedPassword,
      createdAt: new Date().toISOString()
    }
    db.get('users').push(user).write()
    const token: string = createToken({ id: user.id, email: user.email })
    res.status(201).json({
      message: 'User registered successfully',
      token,
      user: { id: user.id, email: user.email }
    })
  } catch (error) {
    res.status(500).json({ error: 'Registration failed' })
  }
})

// Login
server.post('/login', async (req: Request, res: Response): Promise<void> => {
  try {
    const { email, password } = req.body
    if (!email || !password) {
      res.status(400).json({ error: 'email and password required' })
      return
    }
    const user: User | undefined = db.get('users').find({ email }).value()
    if (!user) {
      res.status(401).json({ error: 'Invalid credentials' })
      return
    }
    const validPassword: boolean = await bcrypt.compare(password, user.password)
    if (!validPassword) {
      res.status(401).json({ error: 'Invalid credentials' })
      return
    }
    const token: string = createToken({ id: user.id, email: user.email })
    res.json({
      message: 'Login successful',
      token,
      user: { id: user.id, email: user.email }
    })
  } catch (error) {
    res.status(500).json({ error: 'Login failed' })
  }
})

// Protected user profile route
server.get('/profile', authMiddleware, (req: AuthRequest, res: Response): void => {
  if (!req.user) {
    res.status(401).json({ error: 'Authentication required' })
    return
  }
  const user: User | undefined = usersDB.users.find(u => u.id === req.user?.id)
  if (!user) {
    res.status(404).json({ error: 'User not found' })
    return
  }
  res
      .status(200)
      .json({
        id: user.id,
        email: user.email,
        createdAt: user.createdAt
      })
})

// Apply auth middleware to all other routes
server.use(authMiddleware)
server.use(router)

// Error handling middleware
server.use((err: Error, req: Request, res: Response, next: NextFunction): void => {
  console.error(err.stack)
  res.status(500).json({ error: 'Something went wrong!' })
})

// Start server
server.listen(PORT, (): void => {
  console.log(`Server running on port ${PORT}`)
})
