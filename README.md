# Election Fingerprint System

This project is a simple full-stack voting prototype that can be deployed as one Render web service:

- Frontend: HTML, CSS, and JavaScript in `public`
- Backend: Java HTTP server in `src/com/projectari/voting`
- Storage: serialized data file in `data`
- Deployment: Docker + Render using `render.yaml`

## Features

- Register voters with voter ID, identity number, booth, fingerprint code, support type, and notes
- Register election candidates and members
- Verify voters before voting using a simulated fingerprint check
- Record one vote per voter
- Show live vote totals and percentages
- Keep recent vote records and audit logs
- Include support information for paralyzed or mobility-restricted voters

## Local Run

You need a JDK installed so `java` and `javac` are available.

### Windows

```bat
run.bat
```

### Manual

```bat
javac -d out src\com\projectari\voting\*.java
java -cp out com.projectari.voting.ElectionServer
```

Then open [http://localhost:8080](http://localhost:8080)

## Deploy On Render

1. Push this project to GitHub.
2. Create a new Web Service on Render.
3. Choose the repository.
4. Render will detect the included [render.yaml](D:\projectari\render.yaml) and [Dockerfile](D:\projectari\Dockerfile).
5. Deploy the service.

Render will build the Docker image, start the Java server, and serve both the frontend and backend from one URL.

## Important Hosting Note

This project currently stores election data in a local file inside the running service.

- That is fine for a demo.
- On free or restarted cloud instances, data may be lost.
- For production, replace file storage with a real database such as PostgreSQL or MySQL.

## Notes

- This is a prototype, not a real secure election platform.
- Fingerprint verification is simulated with stored fingerprint codes.
- For a real system, you would need a secure database, authentication, encryption, hardware integration, and legal compliance.
