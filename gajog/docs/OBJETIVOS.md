# GAJOG TKD — Objetivos del producto final

## Objetivo general

Desarrollar e implantar un sistema web para la academia de taekwondo GAJOG que
centralice la matrícula, los horarios, la asistencia, las mensualidades, los
exámenes de ascenso y los torneos, con acceso seguro por roles, pruebas de
software y de seguridad, despliegue en un servidor de aplicaciones, monitoreo
de su funcionamiento y procedimientos automáticos de mantenimiento.

## Objetivos específicos

| # | Objetivo específico | Cómo se cumple en el sistema | Responsable del módulo |
|---|---|---|---|
| 1 | Registrar la matrícula de alumnos y apoderados, y organizar grupos y horarios | Asistente de matrícula en 3 pasos, grupos con varios horarios y cupos | Jorge Navarro Núñez |
| 2 | Controlar la asistencia a clases y el cobro de mensualidades | Pantalla de asistencia por sesión, pagos con validaciones y mensualidades vencidas automáticas | Joaquín Jáuregui |
| 3 | Gestionar los exámenes de ascenso de cinturón | Pago del examen, evaluación por criterios, resultado e historial de cinturones | Luis Alexander Castro Cancino |
| 4 | Organizar torneos de combate, poomsae y rompimiento | Inscripción con categoría automática, llaves, marcador de combate, panel de jueces, ranking y Excel | Amir Santos |
| 5 | Proteger la información según el OWASP Top 10:2025 | 8 controles (A01, A02, A05, A06, A07, A08, A09, A10) y escaneo OWASP ZAP sin alertas altas | Los 4 integrantes |
| 6 | Verificar la calidad con pruebas automatizadas | Pruebas JUnit 5 + Mockito y reporte de cobertura JaCoCo | Los 4 integrantes |
| 7 | Desplegar el sistema en un servidor de aplicaciones | Archivo `gajog.war` generado con Gradle o Maven y desplegado en Apache Tomcat 11 con perfil de producción | Los 4 integrantes |
| 8 | Monitorear la salud y el rendimiento | Logs por niveles en 4 archivos, Spring Boot Actuator, métricas Micrometer/Prometheus y panel `/monitoreo` | Los 4 integrantes |
| 9 | Asegurar el mantenimiento del sistema | Tareas programadas (cron), respaldos automáticos con retención y scripts de respaldo, restauración, build y despliegue | Los 4 integrantes |

## Alcance comprometido vs. construido

| Módulo (BPMN) | Estado |
|---|---|
| Matrícula y apoderados | Completo |
| Grupos y horarios | Completo |
| Asistencia | Completo |
| Mensualidades | Completo |
| Exámenes de ascenso | Completo |
| Torneos (kyorugi, poomsae, rompimiento) | Completo |
| Seguridad (login, roles, OWASP) | Completo |
| Despliegue, monitoreo y mantenimiento | Completo |

## Buenas prácticas aplicadas

- Arquitectura por capas: `controller` → `service` → `repository` → `model`, con DTOs para formularios.
- Spring Boot 4.1, Spring Data JPA, Thymeleaf, Spring Security, Bean Validation, Apache POI.
- Patrones: MVC, Repository, Inyección de dependencias, DTO, Observer (eventos de seguridad), Template (layout Thymeleaf).
- Control de versiones con Git y GitHub: una rama por integrante y Pull Requests revisados antes de fusionar con `main`.
- Credenciales fuera del código (variables de entorno y archivo local ignorado por Git).
