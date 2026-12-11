import type { Metadata } from "next";
import "@fontsource-variable/dm-sans";
import "@fontsource-variable/fraunces";
import "./globals.css";
import "./design-system.css";

export const metadata: Metadata = {
    title: "MediChannel — Lanka Care Hospital Digital Channelling",
    description:
        "Check specialist availability instantly, book physical or online hospital appointments, and track live clinic queues with MediChannel.",
};

export default function RootLayout({
    children,
}: Readonly<{
    children: React.ReactNode;
}>) {
    return (
        <html lang="en">
            <body>
                {children}
            </body>
        </html>
    );
}