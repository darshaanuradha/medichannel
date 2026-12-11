interface PageHeaderProps {
    title: string;
    description: string;
}

export default function PageHeader({
    title,
    description,
}: PageHeaderProps) {
    return (
        <div className="page-header">
            <div>
                <span className="page-kicker">MediChannel workspace</span>
                <h2>{title}</h2>
                <p>{description}</p>
            </div>
        </div>
    );
}